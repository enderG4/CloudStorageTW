"""Optional WebDAV bridge for Windows Explorer and Linux file managers.

The bridge authenticates with normal CloudVault credentials, obtains a JWT and
translates WebDAV operations to the public HTTP API of the API Gateway. It does
not touch the databases or MinIO directly.
"""

import io
import os
import posixpath
import threading
import time
from datetime import datetime
from urllib.parse import quote, unquote

import requests
from cheroot import wsgi
from wsgidav.dav_error import DAVError
from wsgidav.dav_provider import DAVCollection, DAVNonCollection, DAVProvider
from wsgidav.dc.base_dc import BaseDomainController
from wsgidav.wsgidav_app import WsgiDAVApp


API_URL = os.environ.get("CLOUDVAULT_API_URL", "http://localhost:8080").rstrip("/")
PORT = int(os.environ.get("PORT", "8085"))


class _WriteBuffer(io.BytesIO):
    """WsgiDAV closes the PUT stream before calling end_write(), so keep the bytes."""

    def __init__(self):
        super().__init__()
        self.captured = None

    def close(self):
        self.captured = self.getvalue()


def _timestamp(value):
    if not value:
        return None
    try:
        return datetime.fromisoformat(value.replace("Z", "+00:00")).timestamp()
    except ValueError:
        return None


class CloudVaultClient:
    def __init__(self, base_url=API_URL):
        self.base_url = base_url.rstrip("/")
        self.http = requests.Session()

    def login(self, email, password):
        try:
            response = self.http.post(
                f"{self.base_url}/api/auth/login",
                json={"email": email, "password": password},
                timeout=15,
            )
        except requests.RequestException:
            return None
        if response.status_code != 200:
            return None
        return response.json()

    @staticmethod
    def _headers(token):
        return {"Authorization": f"Bearer {token}"}

    @staticmethod
    def _check(response):
        if response.status_code in (200, 201, 204):
            return
        if response.status_code == 401:
            raise DAVError(401)
        if response.status_code == 403:
            raise DAVError(403)
        if response.status_code == 404:
            raise DAVError(404)
        raise DAVError(500)

    def list_folder(self, folder_id, token):
        params = {} if folder_id is None else {"parentId": folder_id}
        response = self.http.get(
            f"{self.base_url}/api/folders",
            headers=self._headers(token),
            params=params,
            timeout=30,
        )
        self._check(response)
        return response.json()

    def download(self, file_id, token):
        response = self.http.get(
            f"{self.base_url}/api/files/{file_id}/download",
            headers=self._headers(token),
            timeout=120,
        )
        self._check(response)
        return response.content, response.headers.get("Content-Type", "application/octet-stream")

    def create_folder(self, name, parent_id, token):
        payload = {"name": name, "parentId": parent_id}
        response = self.http.post(
            f"{self.base_url}/api/folders",
            headers=self._headers(token),
            json=payload,
            timeout=30,
        )
        self._check(response)
        return response.json()

    def upload_new(self, folder_id, name, data, content_type, token):
        form = {"name": name}
        if folder_id is not None:
            form["folderId"] = folder_id
        response = self.http.post(
            f"{self.base_url}/api/files",
            headers=self._headers(token),
            data=form,
            files={"file": (name, io.BytesIO(data), content_type or "application/octet-stream")},
            timeout=120,
        )
        self._check(response)
        return response.json()

    def upload_version(self, file_id, name, data, content_type, token):
        response = self.http.post(
            f"{self.base_url}/api/files/{file_id}/versions",
            headers=self._headers(token),
            files={"file": (name, io.BytesIO(data), content_type or "application/octet-stream")},
            timeout=120,
        )
        self._check(response)
        return response.json()

    def delete_folder(self, folder_id, token):
        response = self.http.delete(
            f"{self.base_url}/api/folders/{folder_id}",
            headers=self._headers(token),
            timeout=30,
        )
        self._check(response)

    def delete_file(self, file_id, token):
        response = self.http.delete(
            f"{self.base_url}/api/files/{file_id}",
            headers=self._headers(token),
            timeout=30,
        )
        self._check(response)

    def rename_folder(self, folder_id, name, token):
        response = self.http.patch(
            f"{self.base_url}/api/folders/{folder_id}",
            headers=self._headers(token),
            json={"name": name},
            timeout=30,
        )
        self._check(response)

    def move_folder(self, folder_id, parent_id, token):
        response = self.http.patch(
            f"{self.base_url}/api/folders/{folder_id}/move",
            headers=self._headers(token),
            json={"parentId": parent_id},
            timeout=30,
        )
        self._check(response)

    def rename_file(self, file_id, name, token):
        response = self.http.patch(
            f"{self.base_url}/api/files/{file_id}",
            headers=self._headers(token),
            json={"name": name},
            timeout=30,
        )
        self._check(response)

    def move_file(self, file_id, parent_id, token):
        response = self.http.patch(
            f"{self.base_url}/api/files/{file_id}/move",
            headers=self._headers(token),
            json={"parentId": parent_id},
            timeout=30,
        )
        self._check(response)


class CloudVaultProvider(DAVProvider):
    def __init__(self):
        super().__init__()
        self.client = CloudVaultClient()

    def get_resource_inst(self, path, environ):
        token = environ.get("cloudvault.token")
        if not token:
            return None
        path = unquote(path)
        if path in ("", "/"):
            return FolderResource("/", None, {}, environ)

        parts = [part for part in path.strip("/").split("/") if part]
        folder_id = None
        current_path = ""
        listing = None

        for index, part in enumerate(parts):
            listing = self.client.list_folder(folder_id, token)
            folder = next(
                (item for item in listing.get("folders", [])
                 if item["name"].casefold() == part.casefold()),
                None,
            )
            if folder is not None:
                folder_id = folder["id"]
                current_path = f"{current_path}/{folder['name']}"
                if index == len(parts) - 1:
                    return FolderResource(current_path, folder["id"], folder, environ)
                continue

            file = next(
                (item for item in listing.get("files", [])
                 if item["name"].casefold() == part.casefold()),
                None,
            )
            if file is not None and index == len(parts) - 1:
                return FileResource(f"{current_path}/{file['name']}", file, environ)
            return self._locked_null_resource(path, environ)
        return self._locked_null_resource(path, environ)

    def _locked_null_resource(self, path, environ):
        """Return a lock-null resource for an existing lock on a missing path.

        WsgiDAV creates a virtual resource when LOCK is called on a URL that
        does not exist yet. Its default lockdiscovery property then resolves the
        lock root through the provider; if the provider returns None, WsgiDAV
        raises AttributeError and the client receives 500. davfs2 performs this
        LOCK before creating every new file, so it interpreted the 500 as a
        read-only share.
        """
        if self.lock_manager is None:
            return None

        ref_url = quote((self.share_path or "") + path)
        if not self.lock_manager.get_url_lock_list(ref_url):
            return None

        stripped = path.rstrip("/")
        parent_path = posixpath.dirname(stripped) or "/"
        if parent_path == path:
            return None

        parent = self.get_resource_inst(parent_path, environ)
        if not isinstance(parent, FolderResource):
            return None

        name = unquote(posixpath.basename(stripped))
        if not name:
            return None
        return NewFileResource(path, parent.folder_id, name, environ)


class FolderResource(DAVCollection):
    def __init__(self, path, folder_id, data, environ):
        super().__init__(path, environ)
        self.folder_id = folder_id
        self.data = data or {}

    @property
    def token(self):
        token = self.environ.get("cloudvault.token")
        if not token:
            raise DAVError(401)
        return token

    def get_content_length(self):
        return None

    def get_content_type(self):
        return None

    def get_etag(self):
        return self.data.get("updatedAt") or self.data.get("createdAt")

    def support_etag(self):
        return True

    def get_creation_date(self):
        return _timestamp(self.data.get("createdAt"))

    def get_last_modified(self):
        return _timestamp(self.data.get("updatedAt") or self.data.get("createdAt"))

    def get_member_list(self):
        listing = self.provider.client.list_folder(self.folder_id, self.token)
        base = self.path.rstrip("/")
        members = []
        for folder in listing.get("folders", []):
            members.append(
                FolderResource(f"{base}/{folder['name']}", folder["id"], folder, self.environ)
            )
        for file in listing.get("files", []):
            members.append(FileResource(f"{base}/{file['name']}", file, self.environ))
        return members

    def get_member(self, name):
        for member in self.get_member_list():
            if member.get_display_name().casefold() == name.casefold():
                return member
        return None

    def get_member_names(self):
        return [member.get_display_name() for member in self.get_member_list()]

    def create_empty_resource(self, name):
        return NewFileResource(f"{self.path.rstrip('/')}/{name}", self.folder_id, name, self.environ)

    def create_collection(self, name):
        created = self.provider.client.create_folder(name, self.folder_id, self.token)
        return FolderResource(
            f"{self.path.rstrip('/')}/{created['name']}", created["id"], created, self.environ
        )

    def support_recursive_delete(self):
        return True

    def handle_delete(self):
        if self.folder_id is None:
            raise DAVError(403)
        self.provider.client.delete_folder(self.folder_id, self.token)
        return True

    def delete(self):
        self.handle_delete()

    def support_recursive_move(self, dest_path):
        return True

    def handle_move(self, dest_path):
        if self.folder_id is None:
            raise DAVError(403)
        self._apply_move(dest_path)
        return True

    def move_recursive(self, dest_path):
        return self.handle_move(dest_path)

    def _apply_move(self, dest_path):
        parent_path = posixpath.dirname(dest_path.rstrip("/")) or "/"
        name = unquote(posixpath.basename(dest_path.rstrip("/")))
        parent = self.provider.get_resource_inst(parent_path, self.environ)
        if not isinstance(parent, FolderResource):
            raise DAVError(409)
        if parent.folder_id != self.folder_id:
            self.provider.client.move_folder(self.folder_id, parent.folder_id, self.token)
        if name and name != self.name:
            self.provider.client.rename_folder(self.folder_id, name, self.token)

    def handle_copy(self, dest_path, *, depth_infinity):
        parent_path = posixpath.dirname(dest_path.rstrip("/")) or "/"
        name = unquote(posixpath.basename(dest_path.rstrip("/")))
        parent = self.provider.get_resource_inst(parent_path, self.environ)
        if not isinstance(parent, FolderResource):
            raise DAVError(409)
        self._copy_into(parent.folder_id, name, depth_infinity)
        return True

    def _copy_into(self, parent_id, name, depth_infinity):
        created = self.provider.client.create_folder(name, parent_id, self.token)
        if not depth_infinity:
            return created
        listing = self.provider.client.list_folder(self.folder_id, self.token)
        for folder in listing.get("folders", []):
            child = FolderResource("", folder["id"], folder, self.environ)
            child._copy_into(created["id"], folder["name"], True)
        for file in listing.get("files", []):
            data, content_type = self.provider.client.download(file["id"], self.token)
            self.provider.client.upload_new(
                created["id"], file["name"], data, content_type, self.token
            )
        return created


class FileResource(DAVNonCollection):
    def __init__(self, path, data, environ):
        super().__init__(path, environ)
        self.data = data
        self._buffer = None
        self._write_content_type = None

    @property
    def token(self):
        token = self.environ.get("cloudvault.token")
        if not token:
            raise DAVError(401)
        return token

    def get_content_length(self):
        return int(self.data.get("size", 0))

    def get_content_type(self):
        return self.data.get("contentType") or "application/octet-stream"

    def get_content(self):
        data, _ = self.provider.client.download(self.data["id"], self.token)
        return io.BytesIO(data)

    def get_etag(self):
        return self.data.get("checksum") or f"v{self.data.get('currentVersion', 1)}"

    def support_etag(self):
        return True

    def support_ranges(self):
        return False

    def get_creation_date(self):
        return _timestamp(self.data.get("createdAt"))

    def get_last_modified(self):
        return _timestamp(self.data.get("updatedAt") or self.data.get("createdAt"))

    def begin_write(self, *, content_type=None):
        self._buffer = _WriteBuffer()
        self._write_content_type = content_type
        return self._buffer

    def end_write(self, *, with_errors):
        if self._buffer is None:
            return
        data = self._buffer.captured
        if data is None:
            data = self._buffer.getvalue()
        self.provider.client.upload_version(
            self.data["id"],
            self.name,
            data,
            self._write_content_type or self.get_content_type(),
            self.token,
        )

    def handle_delete(self):
        self.provider.client.delete_file(self.data["id"], self.token)
        return True

    def delete(self):
        self.handle_delete()

    def handle_move(self, dest_path):
        parent_path = posixpath.dirname(dest_path.rstrip("/")) or "/"
        name = unquote(posixpath.basename(dest_path.rstrip("/")))
        parent = self.provider.get_resource_inst(parent_path, self.environ)
        if not isinstance(parent, FolderResource):
            raise DAVError(409)
        if parent.folder_id != self.data.get("folderId"):
            self.provider.client.move_file(self.data["id"], parent.folder_id, self.token)
        if name and name != self.name:
            self.provider.client.rename_file(self.data["id"], name, self.token)
        return True

    def handle_copy(self, dest_path, *, depth_infinity):
        parent_path = posixpath.dirname(dest_path.rstrip("/")) or "/"
        name = unquote(posixpath.basename(dest_path.rstrip("/")))
        parent = self.provider.get_resource_inst(parent_path, self.environ)
        if not isinstance(parent, FolderResource):
            raise DAVError(409)
        data, content_type = self.provider.client.download(self.data["id"], self.token)
        self.provider.client.upload_new(parent.folder_id, name, data, content_type, self.token)
        return True


class NewFileResource(DAVNonCollection):
    def __init__(self, path, parent_id, name, environ):
        super().__init__(path, environ)
        self.parent_id = parent_id
        self._name = name
        self._buffer = None
        self._write_content_type = None

    def get_display_name(self):
        return self._name

    def get_content_length(self):
        return 0

    def get_content_type(self):
        return self._write_content_type or "application/octet-stream"

    def get_content(self):
        return io.BytesIO(b"")

    def get_etag(self):
        return None

    def support_etag(self):
        return False

    def begin_write(self, *, content_type=None):
        self._buffer = _WriteBuffer()
        self._write_content_type = content_type
        return self._buffer

    def end_write(self, *, with_errors):
        if self._buffer is None:
            return
        data = self._buffer.captured
        if data is None:
            data = self._buffer.getvalue()
        token = self.environ.get("cloudvault.token")
        if not token:
            raise DAVError(401)
        self.provider.client.upload_new(
            self.parent_id,
            self._name,
            data,
            self._write_content_type or "application/octet-stream",
            token,
        )

    def handle_delete(self):
        return True

    def delete(self):
        pass


class CloudVaultDomainController(BaseDomainController):
    def __init__(self, wsgidav_app, config):
        super().__init__(wsgidav_app, config)
        self.client = CloudVaultClient()
        self.cache = {}
        self.lock = threading.Lock()

    def get_domain_realm(self, path_info, environ):
        return "/"

    def require_authentication(self, realm, environ):
        return True

    def supports_http_digest_auth(self):
        return False

    def basic_auth_user(self, realm, user_name, password, environ):
        key = (user_name, password)
        now = time.monotonic()
        with self.lock:
            cached = self.cache.get(key)
        if cached and cached[1] > now:
            environ["cloudvault.token"] = cached[0]
            return True

        result = self.client.login(user_name, password)
        if not result:
            return False
        token = result["accessToken"]
        ttl = max(int(result.get("expiresIn", 3600)) - 60, 60)
        with self.lock:
            self.cache[key] = (token, now + ttl)
        environ["cloudvault.token"] = token
        return True


class _CompatAllowMiddleware:
    """Advertise write methods on collections for davfs2.

    davfs2 inspects the OPTIONS response of the mount root. WsgiDAV only lists
    PUT for existing files, so davfs2 can decide that the share is read-only and
    mount it with the ``ro`` flag. Adding the methods here keeps the mount
    read-write without changing the actual resource handlers.
    """

    def __init__(self, application):
        self.application = application

    def __call__(self, environ, start_response):
        if environ.get("REQUEST_METHOD") != "OPTIONS":
            return self.application(environ, start_response)

        def compat_start_response(status, headers, exc_info=None):
            updated = []
            for name, value in headers:
                if name.lower() == "allow":
                    methods = [method.strip() for method in value.split(",")]
                    for method in ("PUT", "MKCOL"):
                        if method not in methods:
                            methods.append(method)
                    value = ", ".join(methods)
                updated.append((name, value))
            if exc_info is None:
                return start_response(status, updated)
            return start_response(status, updated, exc_info)

        return self.application(environ, compat_start_response)


def build_app():
    provider = CloudVaultProvider()
    config = {
        "host": "0.0.0.0",
        "port": PORT,
        "provider_mapping": {"/": provider},
        "http_authenticator": {
            "domain_controller": CloudVaultDomainController,
            "accept_basic": True,
            "accept_digest": False,
            "default_to_digest": False,
        },
        "simple_dc": {"user_mapping": {"*": False}},
        "property_manager": True,
        "lock_storage": True,
        "dir_browser": {"enable": False},
        "hotfixes": {"emulate_win32_lastmod": True},
        "verbose": 2,
        "logging": {"enable": True},
    }
    wsgidav_app = WsgiDAVApp(config)
    compat_app = _CompatAllowMiddleware(wsgidav_app)

    def application(environ, start_response):
        if environ.get("PATH_INFO") == "/healthz":
            start_response("200 OK", [("Content-Type", "text/plain")])
            return [b"ok"]
        return compat_app(environ, start_response)

    return application


def main():
    application = build_app()
    server = wsgi.Server(
        bind_addr=("0.0.0.0", PORT),
        wsgi_app=application,
        server_name="CloudVault WebDAV bridge",
    )
    print(f"CloudVault WebDAV bridge listening on http://0.0.0.0:{PORT}/", flush=True)
    try:
        server.start()
    except KeyboardInterrupt:
        pass
    finally:
        server.stop()


if __name__ == "__main__":
    main()

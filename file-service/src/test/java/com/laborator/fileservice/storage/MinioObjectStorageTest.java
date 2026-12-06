package com.laborator.fileservice.storage;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.GetObjectResponse;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.ByteArrayInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MinioObjectStorageTest {

    private final MinioClient client = Mockito.mock(MinioClient.class);
    private final MinioObjectStorage storage = new MinioObjectStorage(client, "cloudvault");

    @Test
    void createsBucketWhenMissing() throws Exception {
        when(client.bucketExists(any(BucketExistsArgs.class))).thenReturn(false);

        storage.ensureBucket();

        verify(client).makeBucket(any(MakeBucketArgs.class));
    }

    @Test
    void doesNotCreateExistingBucket() throws Exception {
        when(client.bucketExists(any(BucketExistsArgs.class))).thenReturn(true);

        storage.ensureBucket();

        verify(client, never()).makeBucket(any(MakeBucketArgs.class));
    }

    @Test
    void delegatesPutGetAndDelete() throws Exception {
        GetObjectResponse response = Mockito.mock(GetObjectResponse.class);
        when(client.getObject(any(GetObjectArgs.class))).thenReturn(response);

        storage.put("contents/1", new ByteArrayInputStream(new byte[]{1}), 1, "text/plain");
        assertThat(storage.get("contents/1")).isSameAs(response);
        storage.delete("contents/1");

        verify(client).putObject(any(PutObjectArgs.class));
        verify(client).removeObject(any(RemoveObjectArgs.class));
    }

    @Test
    void wrapsClientFailures() throws Exception {
        when(client.bucketExists(any(BucketExistsArgs.class)))
                .thenThrow(new RuntimeException("minio down"));

        assertThatThrownBy(storage::ensureBucket).isInstanceOf(StorageException.class);
    }
}

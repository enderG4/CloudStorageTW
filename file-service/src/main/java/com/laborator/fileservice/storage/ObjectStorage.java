package com.laborator.fileservice.storage;

import java.io.InputStream;

public interface ObjectStorage {

    void put(String objectKey, InputStream data, long size, String contentType);

    InputStream get(String objectKey);

    void delete(String objectKey);
}

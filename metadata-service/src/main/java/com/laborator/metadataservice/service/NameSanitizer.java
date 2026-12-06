package com.laborator.metadataservice.service;

import com.laborator.metadataservice.exception.ApiException;

public final class NameSanitizer {

    private NameSanitizer() {
    }

    public static String sanitize(String raw) {
        if (raw == null) {
            throw ApiException.badRequest("Numele este obligatoriu.");
        }
        String name = raw.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.replaceAll("\\p{Cntrl}", "").trim();
        if (name.isEmpty() || ".".equals(name) || "..".equals(name)) {
            throw ApiException.badRequest("Nume invalid.");
        }
        if (name.length() > 255) {
            throw ApiException.badRequest("Numele este prea lung.");
        }
        return name;
    }
}

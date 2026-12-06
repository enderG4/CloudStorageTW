package com.laborator.metadataservice.service;

import com.laborator.metadataservice.exception.ApiException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NameSanitizerTest {

    @Test
    void stripsDirectoriesAndTrims() {
        assertThat(NameSanitizer.sanitize("  ../folder/report.txt ")).isEqualTo("report.txt");
        assertThat(NameSanitizer.sanitize("C:\\temp\\note.txt")).isEqualTo("note.txt");
    }

    @Test
    void rejectsEmptyOrDotNames() {
        assertThatThrownBy(() -> NameSanitizer.sanitize("")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> NameSanitizer.sanitize("..")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> NameSanitizer.sanitize(null)).isInstanceOf(ApiException.class);
    }

    @Test
    void rejectsLongNames() {
        assertThatThrownBy(() -> NameSanitizer.sanitize("a".repeat(256)))
                .isInstanceOf(ApiException.class);
    }
}

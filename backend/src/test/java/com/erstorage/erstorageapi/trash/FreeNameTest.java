package com.erstorage.erstorageapi.trash;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class FreeNameTest {

    @Test
    void keepsTheNameIfItIsFree() {
        assertThat(FreeName.find("notes.txt", true, Set.of()::contains)).isEqualTo("notes.txt");
    }

    @Test
    void addsTheFirstFreeNumberBeforeTheExtension() {
        Set<String> taken = Set.of("notes.txt", "notes (1).txt");

        assertThat(FreeName.find("notes.txt", true, taken::contains)).isEqualTo("notes (2).txt");
    }

    @Test
    void foldersKeepTheirDots() {
        assertThat(FreeName.find("v1.2", false, Set.of("v1.2")::contains)).isEqualTo("v1.2 (1)");
    }

    @Test
    void namesThatStartWithADotAreNotSplit() {
        assertThat(FreeName.find(".env", true, Set.of(".env")::contains)).isEqualTo(".env (1)");
    }
}

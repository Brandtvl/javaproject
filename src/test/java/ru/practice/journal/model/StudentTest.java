
package ru.practice.journal.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StudentTest {

    @Test
    void hasOrderReturnsFalseWhenOrderIsMissing() {
        Student student = new Student(
                "Иванов Иван Иванович",
                null,
                null,
                null
        );

        assertFalse(student.hasOrder());
    }

    @Test
    void hasOrderReturnsTrueWhenOrderExists() {
        Student student = new Student(
                "Петров Петр Петрович",
                "перевод",
                "123",
                LocalDate.of(2026, 9, 1)
        );

        assertTrue(student.hasOrder());
    }
}


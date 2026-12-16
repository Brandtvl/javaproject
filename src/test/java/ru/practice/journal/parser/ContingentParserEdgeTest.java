
package ru.practice.journal.parser;

import org.junit.jupiter.api.Test;
import ru.practice.journal.model.Student;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ContingentParserEdgeTest {

    @Test
    void unknownGroupReturnsEmptyList() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/contingent.docx")) {
            List<Student> students = new ContingentParser().parse(
                    in,
                    "НЕТ-ТАКОЙ-ГРУППЫ"
            );

            assertEquals(0, students.size());
        }
    }

    @Test
    void uppercaseOtInAcademicLeaveOrderIsRecognized() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/contingent.docx")) {
            List<Student> students = new ContingentParser().parse(
                    in,
                    "2Р1-НН-9.24"
            );

            Student student = students.get(12);

            assertEquals("Суходоев Тихон Платонович", student.getFio());
            assertEquals("академический отпуск", student.getOrderType());
            assertEquals("202604/16/1-НН", student.getOrderNumber());
            assertEquals(LocalDate.of(2026, 4, 16), student.getOrderDate());
        }
    }
}

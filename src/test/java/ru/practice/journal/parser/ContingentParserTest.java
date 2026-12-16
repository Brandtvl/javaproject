package ru.practice.journal.parser;

import org.junit.jupiter.api.Test;
import ru.practice.journal.model.Student;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ContingentParserTest {

    // Читает настоящий файл контингента из src/test/resources
    private List<Student> readRealFile() throws Exception {
        InputStream in = getClass().getResourceAsStream("/contingent.docx");
        assertNotNull(in, "нет файла contingent.docx в src/test/resources");
        return new ContingentParser().parse(in, "2Р1-НН-9.24");
    }

    @Test
    void readsAllStudents() throws Exception {
        List<Student> students = readRealFile();

        assertEquals(14, students.size());
        assertEquals("Бессонов Лаврентий Дорофеевич", students.get(0).getFio());
        assertEquals("Шелопутин Захар Варламович", students.get(13).getFio());
    }

    @Test
    void studentWithoutOrder() throws Exception {
        Student vetoshkin = readRealFile().get(2);

        assertEquals("Ветошкин Демид Фаддеевич", vetoshkin.getFio());
        assertFalse(vetoshkin.hasOrder());
    }

    @Test
    void transferOrder() throws Exception {
        Student vereshchagin = readRealFile().get(1);

        assertEquals("Верещагин Пантелеймон Прокофьевич", vereshchagin.getFio());
        assertEquals("перевод", vereshchagin.getOrderType());
        assertEquals("202604/01/2-ФНН", vereshchagin.getOrderNumber());
        assertEquals(LocalDate.of(2026, 4, 1), vereshchagin.getOrderDate());
    }

    @Test
    void expulsionOrder() throws Exception {
        Student student = readRealFile().get(10);

        assertEquals("Прянишников Агапий Фотиевич", student.getFio());
        assertEquals("отчисление", student.getOrderType());
        assertEquals("202604/21/1-ФНН", student.getOrderNumber());
        assertEquals(LocalDate.of(2026, 4, 21), student.getOrderDate());
    }

    @Test
    void academicLeaveOrder() throws Exception {
        Student student = readRealFile().get(12);

        assertEquals("Суходоев Тихон Платонович", student.getFio());
        assertEquals("академический отпуск", student.getOrderType());
        assertEquals("202604/16/1-НН", student.getOrderNumber());
        assertEquals(LocalDate.of(2026, 4, 16), student.getOrderDate());
    }

    @Test
    void otherGroupGivesEmptyList() throws Exception {
        InputStream in = getClass().getResourceAsStream("/contingent.docx");
        List<Student> students = new ContingentParser().parse(in, "НЕТ-ТАКОЙ-ГРУППЫ");

        assertEquals(0, students.size());
    }
}

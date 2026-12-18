package ru.practice.journal.excel;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import ru.practice.journal.repository.PlanRepository;
import ru.practice.journal.repository.SubjectRepository;
import ru.practice.journal.repository.TeacherRepository;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

// Журнал, когда тематические планы загружены в PDF (без docx)
class PdfPlansTest {

    private InputStream file(String name) {
        return getClass().getResourceAsStream("/two_groups/" + name);
    }

    @Test
    void designGroupGetsTopicsFromPdf() throws Exception {
        // ОП.05 лежит в файле ОП — какой именно из файлов, генератору знать не нужно
        PlanRepository pdf = PlanRepository.fromPdfs(List.of(
                getClass().getResourceAsStream("/plans/ogse-en.pdf"),
                getClass().getResourceAsStream("/plans/op.pdf")));
        byte[] xlsx = new JournalGenerator(new SubjectRepository(), new TeacherRepository()).generateWithWarnings(
                file("contingent.docx"), null,
                file("fgos_schedule.xlsx"), file("academic_performance.xlsx"), "2Д1-НН-9.24",
                null, pdf).getXlsx();

        try (Workbook journal = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Sheet history = journal.getSheet("ОП.05 История дизайна");
            assertNotNull(history);
            // Строка 9 (номер 8 с нуля), столбец C — тема первого занятия
            assertEquals("1.1. Древние дизайн и реклама", history.getRow(8).getCell(2).getStringCellValue());
            assertEquals("2.1. Баухауз и ВХУТЕМАС", history.getRow(12).getCell(2).getStringCellValue());
        }
    }
}

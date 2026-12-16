package ru.practice.journal.parser;

import org.apache.poi.EmptyFileException;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;

import java.io.InputStream;

// Открытие файлов Excel (.xlsx) и Word (.docx) с понятными ошибками.
//
// Сам POI на плохой файл бросает непонятные исключения
// (EmptyFileException, NotOfficeXmlFileException и т.п.).
// Здесь мы ловим их и бросаем BadFileException с русским текстом.
// name — как назвать файл в тексте ошибки: "успеваемости", "расписания ФГОС"...
public class OfficeFiles {

    public static Workbook openExcel(InputStream in, String name) {
        try {
            return new XSSFWorkbook(in);
        } catch (EmptyFileException e) {
            throw new BadFileException("Файл " + name + " пустой");
        } catch (Exception e) {
            throw new BadFileException("Файл " + name + " не открывается. Нужен файл Excel (.xlsx)");
        }
    }

    public static XWPFDocument openWord(InputStream in, String name) {
        try {
            return new XWPFDocument(in);
        } catch (EmptyFileException e) {
            throw new BadFileException("Файл " + name + " пустой");
        } catch (Exception e) {
            throw new BadFileException("Файл " + name + " не открывается. Нужен файл Word (.docx)");
        }
    }

    // Лист по имени. Если листа нет — понятная ошибка, а не null
    public static Sheet sheet(Workbook workbook, String sheetName, String name) {
        Sheet sheet = workbook.getSheet(sheetName);
        if (sheet == null) {
            throw new BadFileException("В файле " + name + " нет листа «" + sheetName + "»");
        }
        return sheet;
    }
}

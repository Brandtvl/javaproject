package ru.practice.journal.excel;

import java.util.List;

public class JournalGenerationResult {

    private final byte[] xlsx;
    private final List<String> warnings;

    public JournalGenerationResult(byte[] xlsx, List<String> warnings) {
        this.xlsx = xlsx;
        this.warnings = warnings;
    }

    public byte[] getXlsx() {
        return xlsx;
    }

    public List<String> getWarnings() {
        return warnings;
    }
}
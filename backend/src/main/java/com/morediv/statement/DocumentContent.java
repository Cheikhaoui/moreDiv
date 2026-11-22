package com.morediv.statement;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.WorkbookFactory;

/**
 * What can be sent to Claude: a PDF or an image as-is, everything tabular or textual as plain text.
 * The file type is recognised from its first bytes (magic numbers), with the file name only as a hint,
 * because browsers often send a generic content type.
 */
sealed interface DocumentContent {

    /** Claude's per-image limit for base64 images. */
    int MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    /** Keeps one request well inside the context window and the cost predictable. */
    int MAX_TEXT_CHARS = 500_000;

    record Pdf(byte[] bytes) implements DocumentContent {
    }

    /** @param mediaType image/png, image/jpeg, image/gif or image/webp */
    record Image(String mediaType, byte[] bytes) implements DocumentContent {
    }

    record Text(String text) implements DocumentContent {
    }

    static DocumentContent of(StatementDocument document) {
        byte[] b = document.bytes();
        if (b == null || b.length == 0) {
            throw new UnsupportedDocumentException("The file is empty.");
        }
        String name = document.filename() == null ? "" : document.filename().toLowerCase(Locale.ROOT);

        if (startsWith(b, "%PDF".getBytes(StandardCharsets.US_ASCII))) {
            return new Pdf(b);
        }
        String imageType = imageType(b);
        if (imageType != null) {
            if (b.length > MAX_IMAGE_BYTES) {
                throw new UnsupportedDocumentException("The image is larger than 5 MB. Use a smaller screenshot.");
            }
            return new Image(imageType, b);
        }
        boolean zip = startsWith(b, new byte[] {'P', 'K', 3, 4});
        boolean ole = startsWith(b, new byte[] {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0});
        if ((zip && (name.endsWith(".xlsx") || name.endsWith(".xlsm"))) || (ole && name.endsWith(".xls"))) {
            return text(spreadsheetToText(b));
        }
        if (zip || ole) {
            throw new UnsupportedDocumentException(
                    "This file type is not supported. Use PDF, Excel (.xlsx/.xls), CSV, text or an image.");
        }
        if (looksLikeText(b)) {
            return text(new String(b, StandardCharsets.UTF_8).replace("﻿", ""));
        }
        throw new UnsupportedDocumentException(
                "This file type is not supported. Use PDF, Excel (.xlsx/.xls), CSV, text or an image.");
    }

    private static Text text(String text) {
        if (text.isBlank()) {
            throw new UnsupportedDocumentException("The file contains no text.");
        }
        if (text.length() > MAX_TEXT_CHARS) {
            throw new UnsupportedDocumentException("The file is too long. Split it into smaller periods.");
        }
        return new Text(text);
    }

    /**
     * Every sheet as "cell | cell | ..." lines. DataFormatter returns what Excel displays (dates and
     * numbers as formatted in the sheet, formula results instead of formulas).
     */
    static String spreadsheetToText(byte[] bytes) {
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            var formatter = new DataFormatter(Locale.ROOT);
            var evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            var out = new StringBuilder();
            for (Sheet sheet : workbook) {
                out.append("## Sheet: ").append(sheet.getSheetName()).append('\n');
                for (Row row : sheet) {
                    var line = new StringBuilder();
                    short last = row.getLastCellNum();
                    for (int c = 0; c < last; c++) {
                        if (c > 0) {
                            line.append(" | ");
                        }
                        var cell = row.getCell(c);
                        if (cell != null) {
                            line.append(formatter.formatCellValue(cell, evaluator).replace('\n', ' '));
                        }
                    }
                    if (!line.toString().replace("|", "").isBlank()) {
                        out.append(line).append('\n');
                    }
                }
            }
            return out.toString();
        } catch (IOException | RuntimeException e) {
            throw new UnsupportedDocumentException("The Excel file could not be read. Is it password-protected or damaged?", e);
        }
    }

    private static String imageType(byte[] b) {
        if (startsWith(b, new byte[] {(byte) 0x89, 'P', 'N', 'G'})) return "image/png";
        if (startsWith(b, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF})) return "image/jpeg";
        if (startsWith(b, "GIF8".getBytes(StandardCharsets.US_ASCII))) return "image/gif";
        if (b.length >= 12 && startsWith(b, "RIFF".getBytes(StandardCharsets.US_ASCII))
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        return null;
    }

    /** No NUL bytes in the first 8 KB: a CSV/TXT export, not some other binary format. */
    private static boolean looksLikeText(byte[] b) {
        for (int i = 0; i < Math.min(b.length, 8192); i++) {
            if (b[i] == 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean startsWith(byte[] b, byte[] prefix) {
        if (b.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (b[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }
}

package com.morediv.statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class DocumentContentTest {

    @Test
    void pdfIsSentAsIs() {
        var content = DocumentContent.of(doc("statement.pdf", "%PDF-1.7 ...".getBytes(StandardCharsets.US_ASCII)));
        assertThat(content).isInstanceOf(DocumentContent.Pdf.class);
    }

    @Test
    void imagesAreRecognisedByTheirFirstBytesNotTheirName() {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
        assertThat(DocumentContent.of(doc("screenshot", png))).isEqualTo(new DocumentContent.Image("image/png", png))
                .isNotNull();
        assertThat(((DocumentContent.Image) DocumentContent.of(doc("photo.png", jpeg))).mediaType()).isEqualTo("image/jpeg");
    }

    @Test
    void csvBecomesTextWithoutByteOrderMark() {
        var content = DocumentContent.of(doc("trades.csv", "﻿Date,Symbol,Qty\n2026-01-10,KO,10\n".getBytes(StandardCharsets.UTF_8)));
        assertThat(((DocumentContent.Text) content).text()).startsWith("Date,Symbol,Qty").contains("KO,10");
    }

    @Test
    void excelBecomesOneLinePerRowWithDisplayedValues() throws Exception {
        byte[] xlsx;
        try (var wb = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            var sheet = wb.createSheet("Trades");
            var header = sheet.createRow(0);
            header.createCell(0).setCellValue("Date");
            header.createCell(1).setCellValue("Symbol");
            header.createCell(2).setCellValue("Quantity");
            header.createCell(3).setCellValue("Price");
            var row = sheet.createRow(1);
            var date = row.createCell(0);
            date.setCellValue(LocalDate.of(2026, 1, 10));
            var style = wb.createCellStyle();
            style.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("yyyy-mm-dd"));
            date.setCellStyle(style);
            row.createCell(1).setCellValue("HSBA.L");
            row.createCell(2).setCellValue(160);
            row.createCell(3).setCellFormula("1302.5*1"); // formula: its result is sent, not the formula
            wb.write(out);
            xlsx = out.toByteArray();
        }

        var text = ((DocumentContent.Text) DocumentContent.of(doc("Trades.XLSX", xlsx))).text();

        assertThat(text).isEqualTo("""
                ## Sheet: Trades
                Date | Symbol | Quantity | Price
                2026-01-10 | HSBA.L | 160 | 1302.5
                """);
    }

    @Test
    void rejectsEmptyUnknownAndOversizedFiles() {
        assertThatThrownBy(() -> DocumentContent.of(doc("a.pdf", new byte[0])))
                .isInstanceOf(UnsupportedDocumentException.class).hasMessageContaining("empty");
        byte[] docx = {'P', 'K', 3, 4, 0, 0};
        assertThatThrownBy(() -> DocumentContent.of(doc("letter.docx", docx)))
                .isInstanceOf(UnsupportedDocumentException.class).hasMessageContaining("not supported");
        byte[] bigPng = new byte[DocumentContent.MAX_IMAGE_BYTES + 1];
        bigPng[0] = (byte) 0x89; bigPng[1] = 'P'; bigPng[2] = 'N'; bigPng[3] = 'G';
        assertThatThrownBy(() -> DocumentContent.of(doc("big.png", bigPng)))
                .isInstanceOf(UnsupportedDocumentException.class).hasMessageContaining("5 MB");
    }

    private static StatementDocument doc(String name, byte[] bytes) {
        return new StatementDocument(name, "application/octet-stream", bytes);
    }
}

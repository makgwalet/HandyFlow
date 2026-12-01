package za.co.handyflow.platform.compliancetender.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static za.co.handyflow.platform.compliancetender.application.internal.FileSignatureRules.*;

class FileSignatureRulesTest {

    private static final byte[] PDF = "%PDF-1.4\n1 0 obj".getBytes();
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0};
    private static final byte[] JPG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0};
    private static final byte[] ZIP = {'P', 'K', 0x03, 0x04, 0};
    private static final byte[] OLE = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1};
    private static final byte[] EXE = {'M', 'Z', (byte) 0x90, 0, 3, 0};

    @Test
    void detect_recognisesTheCommonTypes() {
        assertThat(detect(PDF)).isEqualTo(Detected.PDF);
        assertThat(detect(PNG)).isEqualTo(Detected.PNG);
        assertThat(detect(JPG)).isEqualTo(Detected.JPEG);
        assertThat(detect(ZIP)).isEqualTo(Detected.OOXML);
        assertThat(detect(OLE)).isEqualTo(Detected.OLE);
        assertThat(detect(EXE)).isEqualTo(Detected.PROGRAM);
        assertThat(detect("#!/bin/sh\nrm -rf".getBytes())).isEqualTo(Detected.PROGRAM);
        assertThat(detect("just some text".getBytes())).isEqualTo(Detected.UNKNOWN);
        assertThat(detect(new byte[]{1})).isEqualTo(Detected.UNKNOWN);
        assertThat(detect(null)).isEqualTo(Detected.UNKNOWN);
    }

    @Test
    @DisplayName("a PDF with a little junk before its marker is still a PDF")
    void detect_pdfWithLeadingJunk() {
        assertThat(detect(("\r\n\r\n  junk  %PDF-1.7").getBytes())).isEqualTo(Detected.PDF);
    }

    @Test
    void problem_acceptsHonestFiles() {
        assertThat(problem("tax.pdf", PDF, DOCUMENT_TYPES)).isNull();
        assertThat(problem("ID.JPG", JPG, DOCUMENT_TYPES)).isNull();
        assertThat(problem("ID.jpeg", JPG, DOCUMENT_TYPES)).isNull();
        assertThat(problem("scan.png", PNG, RECEIPT_TYPES)).isNull();
        assertThat(problem("pricing.xlsx", ZIP, DOCUMENT_TYPES)).isNull();
        assertThat(problem("letter.doc", OLE, DOCUMENT_TYPES)).isNull();
    }

    @Test
    @DisplayName("a program renamed to .pdf is refused, and so is a PNG called .pdf")
    void problem_refusesRenamedFiles() {
        assertThat(problem("tax-clearance.pdf", EXE, DOCUMENT_TYPES)).contains("program");
        assertThat(problem("tax.pdf", PNG, DOCUMENT_TYPES)).contains("named like a PDF").contains("PNG");
    }

    @Test
    void problem_refusesUnknownContentAndNames() {
        assertThat(problem("notes.pdf", "hello world".getBytes(), DOCUMENT_TYPES)).contains("not a recognised document");
        assertThat(problem("tax.exe", PDF, DOCUMENT_TYPES)).contains("file name must end");
        assertThat(problem(null, PDF, DOCUMENT_TYPES)).contains("file name must end");
        assertThat(problem("tax", PDF, DOCUMENT_TYPES)).contains("file name must end");
    }

    @Test
    @DisplayName("receipts are narrower than documents: a Word file is a valid document but not a receipt")
    void problem_receiptsAreNarrower() {
        assertThat(problem("receipt.docx", ZIP, DOCUMENT_TYPES)).isNull();
        assertThat(problem("receipt.docx", ZIP, RECEIPT_TYPES)).contains("not accepted here");
    }
}

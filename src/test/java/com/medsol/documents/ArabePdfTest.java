package com.medsol.documents;

import com.itextpdf.io.font.FontProgram;
import com.itextpdf.io.font.FontProgramFactory;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Arabe dans les PDF : formes des lettres, ordre d'affichage, police intégrée ; ordonnance d'un patient au nom arabe. */
class ArabePdfTest {

    @Test
    void lettersTakeTheirContextualFormAndLamAlifBecomesALigature() {
        // سلام : sin initial, lam-alif final (ligature), mim isolé (l'alif ne se lie pas à la suite)
        assertThat(TexteArabe.former("سلام")).isEqualTo("ﺳﻼﻡ");
        // محمد : initial, médian, médian, final
        assertThat(TexteArabe.former("محمد")).isEqualTo("ﻣﺤﻤﺪ");
        // sans arabe : inchangé
        assertThat(TexteArabe.former("Benali")).isEqualTo("Benali");
        assertThat(TexteArabe.contient("BENALI Karim")).isFalse();
        assertThat(TexteArabe.contient("محمد")).isTrue();
    }

    @Test
    void arabicRunsAreWrittenRightToLeftInsideAFrenchLine() {
        List<TexteArabe.Morceau> m = TexteArabe.morceaux("Nom : محمد");
        assertThat(m).containsExactly(new TexteArabe.Morceau("Nom : ", false), new TexteArabe.Morceau("ﺪﻤﺤﻣ", true));
    }

    @Test
    void signsMissingFromTheArabicFontStayInTheDocumentFont() throws Exception {
        try (PdfDocument pdf = new PdfDocument(new com.itextpdf.kernel.pdf.PdfWriter(new java.io.ByteArrayOutputStream()))) {
            List<com.itextpdf.layout.element.Text> t = TexteArabe.textes("M. محمد (سلام)", pdf);
            for (com.itextpdf.layout.element.Text morceau : t) {
                if (!morceau.hasOwnProperty(com.itextpdf.layout.properties.Property.FONT)) continue;   // police du document
                for (char c : morceau.getText().toCharArray()) assertThat(TexteArabe.aLeGlyphe(c)).as("'%s' écrit en police arabe", c).isTrue();
            }
            assertThat(t).anyMatch(m -> m.getText().contains("(") && !m.hasOwnProperty(com.itextpdf.layout.properties.Property.FONT));
            assertThat(t).anyMatch(m -> m.getText().contains(")") && !m.hasOwnProperty(com.itextpdf.layout.properties.Property.FONT));
            pdf.addNewPage();
        }
    }

    @Test
    void theEmbeddedFontHasEveryShapeTheShaperProduces() throws Exception {
        FontProgram police;
        try (InputStream in = TexteArabe.class.getResourceAsStream(TexteArabe.POLICE)) {
            police = FontProgramFactory.createFont(in.readAllBytes());
        }
        StringBuilder lettres = new StringBuilder();
        for (char c = 'ء'; c <= 'ي'; c++) if (c < 'ػ' || c > 'ـ') lettres.append(c);
        lettres.append("پچژڤکگی");
        for (char c : lettres.toString().toCharArray()) {
            // isolée, initiale, médiane, finale (le tatweel force la liaison) ; puis les ligatures lam-alif
            for (String contexte : new String[]{"" + c, c + "ـ", "ـ" + c + "ـ", "ـ" + c}) {
                for (char f : TexteArabe.former(contexte).toCharArray()) {
                    if (f != 'ـ') assertThat(police.getGlyph(f)).as("glyphe %04X (lettre %04X)", (int) f, (int) c).isNotNull();
                }
            }
        }
        for (String la : new String[]{"لا", "لأ", "لإ", "لآ", "ـلا"}) {
            for (char f : TexteArabe.former(la).toCharArray()) if (f != 'ـ') assertThat(police.getGlyph(f)).isNotNull();
        }
    }

    @Test
    void prescriptionWithAnArabicPatientName() throws Exception {
        byte[] pdf = new DocumentsPdf().ordonnance(DocumentsPdf.Cadre.VIDE, "العلوي", "محمد", "35 ans", LocalDate.of(2026, 11, 16), List.of(), null);
        try (PdfDocument d = new PdfDocument(new PdfReader(new ByteArrayInputStream(pdf)))) {
            String texte = PdfTextExtractor.getTextFromPage(d.getPage(1));
            // lettres liées : formes initiales, médianes et finales écrites telles quelles (محمد)
            assertThat(texte).contains("ﺪﻤﺤﻣ").contains("35 ans");
            // ligne arabe : prénom à gauche, nom à droite (lecture de droite à gauche). Une forme isolée partage le
            // glyphe de la lettre de base, que l'extraction relit : comparaison après normalisation NFKC.
            assertThat(java.text.Normalizer.normalize(texte, java.text.Normalizer.Form.NFKC))
                    .contains(java.text.Normalizer.normalize("ﺪﻤﺤﻣ ﻱﻮﻠﻌﻟﺍ", java.text.Normalizer.Form.NFKC));
        }
        // police arabe intégrée (sous-ensemble) au document
        assertThat(new String(pdf, StandardCharsets.ISO_8859_1)).contains("NotoNaskhArabic").contains("FontFile2");
    }

    @Test
    void letterAndReportForAPatientWithAnArabicName() throws Exception {
        // « Concernant : <nom>\n » : la ligne vide après le saut de ligne ne doit pas faire échouer la mise en forme
        byte[] lettre = new DocumentsPdf().lettre(DocumentsPdf.Cadre.VIDE, "Oujda", LocalDate.of(2026, 11, 16), null, "العلوي محمد", null, "Texte.", "Dr Test");
        byte[] compteRendu = new DocumentsPdf().compteRendu(DocumentsPdf.Cadre.VIDE, "COMPTE RENDU", "ECG", LocalDate.of(2026, 11, 16),
                "العلوي محمد", null, null, "Rythme sinusal", null, "Dr Test");
        for (byte[] pdf : List.of(lettre, compteRendu)) {
            try (PdfDocument d = new PdfDocument(new PdfReader(new ByteArrayInputStream(pdf)))) {
                assertThat(PdfTextExtractor.getTextFromPage(d.getPage(1))).contains("ﺪﻤﺤﻣ");
            }
        }
        assertThat(TexteArabe.morceaux("")).isEmpty();
    }

    @Test
    void aPrescriptionWithoutArabicDoesNotEmbedTheArabicFont() {
        byte[] pdf = new DocumentsPdf().ordonnance(DocumentsPdf.Cadre.VIDE, "Benali", "Karim", "35 ans", LocalDate.of(2026, 11, 16), List.of(), null);
        assertThat(new String(pdf, StandardCharsets.ISO_8859_1)).doesNotContain("NotoNaskhArabic");
    }
}

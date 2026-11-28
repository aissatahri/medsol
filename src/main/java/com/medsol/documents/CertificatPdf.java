package com.medsol.documents;

import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.layout.borders.SolidBorder;
import com.itextpdf.layout.element.Div;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.properties.TextAlignment;
import com.medsol.documents.DocumentsPdf.Cadre;

import java.time.LocalDate;

import static com.medsol.documents.PdfCommun.*;

/** Certificats (A5). */
final class CertificatPdf {

    private CertificatPdf() {}

    /** Certificat (generateGenericCertificat du bureau). */
    static byte[] creer(Cadre cadreDoc, String titre, String contenu, String signatureMedecin, LocalDate date) {
        MiseEnPage m = cadreDoc.mise("CERTIFICAT");
        float haut = m.hautPt(cadreDoc.entete() != null ? 125f : 90f);
        return pdf(cadreDoc.entete(), m, haut, m.basPt(30f), m.gauchePt(24f), m.droitePt(24f), doc -> {
            Rendu r = new Rendu(m, doc);
            doc.add(new Paragraph("").setMarginTop(6));
            r.ajouter("TITRE", r.style(new Paragraph(titre).setTextAlignment(TextAlignment.CENTER).setUnderline(), "TITRE", TITRE));
            r.ajouter("DATE", r.style(new Paragraph(cadreDoc.ville() == null ? "Date : " + date.format(JOUR) : "Fait à " + cadreDoc.faitLe(date))
                    .setTextAlignment(TextAlignment.RIGHT), "DATE", TEXTE));
            doc.add(new Paragraph("").setBorderBottom(new SolidBorder(new DeviceRgb(0, 0, 0), 1)).setMarginBottom(6));
            doc.add(r.style(TexteArabe.paragraphe(contenu, doc.getPdfDocument()).setTextAlignment(TextAlignment.LEFT).setMarginTop(6).setMarginBottom(6), "TEXTE", TEXTE));
            doc.add(new Paragraph("").setMarginTop(8));
            float tSig = m.taille("SIGNATURE");
            r.ajouter("SIGNATURE", new Div().setKeepTogether(true)
                    .add(new Paragraph("Signature et cachet du médecin").setTextAlignment(TextAlignment.RIGHT).setFontSize(tSig))
                    .add(new Paragraph(signatureMedecin).setTextAlignment(TextAlignment.RIGHT).setFontSize(tSig).setBold()));
            r.terminer();
        });
    }
}

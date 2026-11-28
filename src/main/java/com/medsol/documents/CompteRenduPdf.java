package com.medsol.documents;

import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.layout.borders.SolidBorder;
import com.itextpdf.layout.element.Div;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.properties.TextAlignment;
import com.medsol.documents.DocumentsPdf.Cadre;
import com.medsol.documents.DocumentsPdf.EnTete;

import java.time.LocalDate;

import static com.medsol.documents.PdfCommun.*;

/** Compte rendu d'examen (A4). */
final class CompteRenduPdf {

    private CompteRenduPdf() {}

    /** Compte rendu d'examen (generateCompteRenduETTPdf du bureau, généralisé aux spécialités) : A4. */
    static byte[] creer(Cadre cadreDoc, String titre, String sousTitre, LocalDate date, String patient, LocalDate naissance, Integer age,
                              String contenu, String conclusion, String signature) {
        MiseEnPage m = cadreDoc.mise("COMPTE_RENDU");
        EnTete entete = cadreDoc.entete();
        return a4(entete, m, m.hautPt(entete != null ? 130 : 50), m.droitePt(36), m.basPt(50), m.gauchePt(36), doc -> {
            Rendu r = new Rendu(m, doc);
            if (entete == null && m.haut() == null) doc.add(new Paragraph("").setMarginBottom(40));
            r.ajouter("TITRE", r.style(new Paragraph(titre).setTextAlignment(TextAlignment.CENTER).setUnderline().setMarginTop(10).setMarginBottom(5),
                    "TITRE", TITRE + 2));
            r.ajouter("SOUS_TITRE", r.style(new Paragraph(sousTitre).setTextAlignment(TextAlignment.CENTER).setMarginBottom(15), "SOUS_TITRE", TEXTE + 2));
            doc.add(new Paragraph("").setBorderBottom(new SolidBorder(new DeviceRgb(0, 0, 0), 1)).setMarginBottom(10));
            r.ajouter("DATE", r.style(new Paragraph("Date de l'examen : " + date.format(JOUR)).setMarginBottom(15), "DATE", TEXTE));
            float tp = m.taille("PATIENT");
            r.ajouter("PATIENT", new Div()
                    .add(new Paragraph("Informations du Patient").setBold().setFontSize(tp + 1).setMarginBottom(5))
                    .add(TexteArabe.paragraphe("Nom : " + patient + "\nDate de naissance : " + (naissance != null ? naissance.format(JOUR) : "Non renseigné")
                            + (age != null ? "\nÂge : " + age + " ans" : ""), doc.getPdfDocument()).setFontSize(tp).setMarginBottom(20)));
            doc.add(new Paragraph("").setBorderBottom(new SolidBorder(new DeviceRgb(200, 200, 200), 0.5f)).setMarginBottom(15));
            float t = m.taille("TEXTE");
            doc.add(new Paragraph("Compte Rendu de l'Examen").setBold().setFontSize(t + 1).setMarginBottom(10));
            doc.add(new Paragraph(contenu).setTextAlignment(TextAlignment.JUSTIFIED).setFontSize(t).setMarginBottom(30));
            if (conclusion != null && !conclusion.isBlank()) {
                doc.add(new Paragraph("Conclusion").setBold().setFontSize(t + 1).setMarginBottom(8));
                doc.add(new Paragraph(conclusion.strip()).setTextAlignment(TextAlignment.JUSTIFIED).setFontSize(t).setItalic().setMarginBottom(30));
            }
            float ts = m.taille("SIGNATURE");
            r.ajouter("SIGNATURE", new Div().setKeepTogether(true)
                    .add(new Paragraph("Signature et cachet du médecin").setTextAlignment(TextAlignment.RIGHT).setFontSize(ts).setMarginTop(30))
                    .add(new Paragraph(signature).setTextAlignment(TextAlignment.RIGHT).setFontSize(ts).setBold()));
            r.terminer();
        });
    }
}

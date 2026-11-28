package com.medsol.documents;

import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Text;
import com.itextpdf.layout.properties.TextAlignment;
import com.medsol.documents.DocumentsPdf.Cadre;
import com.medsol.documents.DocumentsPdf.EnTete;

import java.time.LocalDate;

import static com.medsol.documents.PdfCommun.*;

/** Lettre de référence à un confrère (A4). */
final class LettrePdf {

    private LettrePdf() {}

    /** Lettre de référence (generateLettreOrientationA4 du bureau) : A4, paragraphes séparés par une ligne vide. */
    static byte[] creer(Cadre cadreDoc, String lieu, LocalDate date, String destinataire, String patient, LocalDate naissance, String contenu, String signature) {
        MiseEnPage m = cadreDoc.mise("LETTRE");
        EnTete entete = cadreDoc.entete();
        return a4(entete, m, m.hautPt(entete != null ? 130 : 50), m.droitePt(40), m.basPt(40), m.gauchePt(40), doc -> {
            Rendu r = new Rendu(m, doc);
            r.ajouter("TITRE", r.style(new Paragraph("Lettre de Référence").setTextAlignment(TextAlignment.CENTER).setMarginBottom(15f), "TITRE", TITRE + 2));
            r.ajouter("DATE", r.style(new Paragraph("Fait à " + lieu + ", le " + date.format(JOUR)).setTextAlignment(TextAlignment.RIGHT).setMarginBottom(15f),
                    "DATE", TEXTE - 1));
            float t = m.taille("TEXTE");
            if (destinataire != null && !destinataire.isBlank()) {
                r.ajouter("DESTINATAIRE", new Paragraph().add(new Text("À l'attention de : ").setBold()).add(destinataire)
                        .setFontSize(m.taille("DESTINATAIRE")).setMarginBottom(8f));
            }
            Paragraph info = TexteArabe.ajouter(new Paragraph().setFontSize(m.taille("PATIENT")).setMarginBottom(15f).add(new Text("Concernant : ").setBold()),
                    patient + "\n", doc.getPdfDocument());
            if (naissance != null) info.add(new Text("Né(e) le : ").setBold()).add(naissance.format(JOUR));
            r.ajouter("PATIENT", info);
            for (String para : contenu.replace("\r", "").split("\n\n")) {
                if (!para.isBlank()) doc.add(new Paragraph(para.strip()).setFontSize(t).setTextAlignment(TextAlignment.JUSTIFIED).setMarginBottom(8f).setFirstLineIndent(15f));
            }
            doc.add(new Paragraph("").setMarginTop(20f));
            r.ajouter("SIGNATURE", new Paragraph().setFontSize(m.taille("SIGNATURE")).setTextAlignment(TextAlignment.RIGHT)
                    .add(new Text("Signature et cachet\n\n").setBold()).add(signature));
            r.terminer();
        });
    }
}

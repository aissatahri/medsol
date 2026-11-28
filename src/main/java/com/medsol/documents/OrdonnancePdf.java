package com.medsol.documents;

import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.layout.borders.Border;
import com.itextpdf.layout.borders.SolidBorder;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Div;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.element.Text;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.UnitValue;
import com.itextpdf.layout.properties.VerticalAlignment;
import com.medsol.documents.DocumentsPdf.Cadre;
import com.medsol.documents.DocumentsPdf.ProchainRdv;
import com.medsol.dossier.OrdonnanceRepository;

import java.time.format.DateTimeFormatter;
import java.time.LocalDate;
import java.util.List;

import static com.medsol.documents.PdfCommun.*;

/** Ordonnance (A5, feuille préimprimée du cabinet). */
final class OrdonnancePdf {

    private OrdonnancePdf() {}

    /** Ordonnance (ordonnance_*.pdf du bureau) ; {@code precisions} : âge, et poids de l'enfant (« 4 ans · 16 kg »). */
    static byte[] creer(Cadre cadreDoc, String nom, String prenom, String precisions, LocalDate date,
                             List<OrdonnanceRepository.Ligne> lignes, ProchainRdv rdv) {
        MiseEnPage m = cadreDoc.mise("ORDONNANCE");
        return pdf(cadreDoc.entete(), m, m.hautPt(cadreDoc.margeHaut()), m.basPt(50f), m.gauchePt(30f), m.droitePt(30f), doc -> {
            Rendu r = new Rendu(m, doc);
            r.ajouter("DATE", r.style(new Paragraph(cadreDoc.faitLe(date)).setTextAlignment(TextAlignment.RIGHT).setMarginBottom(4),
                    "DATE", cadreDoc.ville() == null ? TITRE : TEXTE));

            boolean avecRdv = rdv != null && m.visible("RDV");
            Table cadre = new Table(avecRdv ? UnitValue.createPercentArray(new float[]{2f, 1f}) : UnitValue.createPercentArray(new float[]{1f}))
                    .setWidth(UnitValue.createPercentValue(100)).setBackgroundColor(FOND_PATIENT).setBorder(new SolidBorder(VERT, 1));
            Paragraph qui = new Paragraph();
            for (Text nomPatient : TexteArabe.textes(upper(nom) + " " + prenom, doc.getPdfDocument())) {   // nom éventuellement en arabe
                nomPatient.setFontSize(m.taille("PATIENT"));
                if (m.gras("PATIENT")) nomPatient.setBold();
                qui.add(nomPatient);
            }
            if (precisions != null && !precisions.isBlank() && m.visible("PRECISIONS")) {
                qui.add(new Text("\n" + precisions).setFontSize(m.taille("PRECISIONS")).setFontColor(ARDOISE));
            }
            cadre.addCell(new Cell().add(qui)
                    .setBackgroundColor(FOND_PATIENT).setPadding(10).setBorder(Border.NO_BORDER));
            if (avecRdv) {
                String libelle = "RDV : " + rdv.date().format(JOUR) + (rdv.heure() != null ? " " + rdv.heure().format(DateTimeFormatter.ofPattern("HH:mm")) : "");
                float taille = m.taille("RDV");
                cadre.addCell(new Cell().add(new Paragraph(libelle).setFontSize(taille).setTextAlignment(TextAlignment.RIGHT).setFixedLeading(taille + 2))
                        .setBackgroundColor(FOND_PATIENT).setPadding(10).setBorder(Border.NO_BORDER).setVerticalAlignment(VerticalAlignment.MIDDLE));
            }
            r.ajouter("PATIENT", cadre);
            if (!m.place("PATIENT")) doc.add(new Paragraph("").setMarginBottom(3));

            float tMed = m.taille("MEDICAMENT");
            float tPos = m.taille("POSOLOGIE");
            int n = 1;
            for (OrdonnanceRepository.Ligne l : lignes) {
                Text nomMed = new Text(l.medicament() == null ? "" : l.medicament()).setFontSize(tMed);
                Text numero = new Text(n + ". ").setFontSize(tMed).setFontColor(VERT);
                if (m.gras("MEDICAMENT")) { nomMed.setBold(); numero.setBold(); }
                Paragraph med = new Paragraph().add(numero).add(nomMed).setMarginBottom(0);
                if (l.forme() != null && !l.forme().isBlank()) med.add(new Text(" " + l.forme()).setFontSize(tPos).setItalic());
                doc.add(med);
                // DCI sous le nom commercial : le pharmacien peut proposer un générique
                if (m.visible("DCI") && !texte(l.dci()).isEmpty() && !texte(l.dci()).equalsIgnoreCase(texte(l.medicament()))) {
                    doc.add(new Paragraph("DCI : " + texte(l.dci())).setFontSize(m.taille("DCI")).setFontColor(ARDOISE).setMarginLeft(16).setMarginBottom(0));
                }
                // Posologie « dose pendant durée », puis la remarque, comme le bureau en mode structuré
                StringBuilder posologie = new StringBuilder(texte(l.dose()));
                if (!texte(l.duree()).isEmpty()) posologie.append(posologie.isEmpty() ? "" : " pendant ").append(texte(l.duree()));
                Text pos = new Text(posologie.toString()).setFontSize(tPos);
                if (m.gras("POSOLOGIE")) pos.setBold();
                Paragraph p = new Paragraph().add(new Text("   • ").setFontColor(BLEU)).add(pos);
                if (!texte(l.remarque()).isEmpty()) {
                    p.add(new Text("  •  ").setFontColor(JAUNE)).add(new Text(texte(l.remarque())).setFontSize(tPos).setItalic().setFontColor(ARDOISE));
                }
                doc.add(p.setMarginLeft(10).setMarginBottom(1));
                if (n < lignes.size()) {
                    doc.add(new Paragraph("").setMarginTop(1).setMarginBottom(2).setBorderBottom(new SolidBorder(new DeviceRgb(236, 240, 241), 1)));
                }
                n++;
            }
            // Feuille préimprimée : rien en dehors des médicaments (la signature et le cachet vont dans la zone prévue)
            if (cadreDoc.entete() != null) {
                r.ajouter("SIGNATURE", new Div().setKeepTogether(true).setMarginTop(14)
                        .add(r.style(new Paragraph("Signature et cachet du médecin").setTextAlignment(TextAlignment.RIGHT).setFontColor(ARDOISE),
                                "SIGNATURE", TEXTE - 2)));
            }
            r.terminer();
        });
    }
}

package com.medsol.documents;

import com.itextpdf.layout.borders.Border;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Div;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.element.Text;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.UnitValue;
import com.itextpdf.layout.properties.VerticalAlignment;
import com.medsol.documents.DocumentsPdf.Cadre;
import com.medsol.dossier.ExamenRepository;

import java.time.LocalDate;
import java.util.List;

import static com.medsol.documents.PdfCommun.*;

/** Demande d'analyses ou d'imagerie (A5). */
final class DemandeExamensPdf {

    private DemandeExamensPdf() {}

    /** Demande d'analyses ou d'imagerie (demande_analyse_*.pdf / demande_imagerie_*.pdf du bureau). */
    static byte[] creer(Cadre cadreDoc, ExamenRepository.Genre genre, String nom, String prenom, LocalDate date, List<ExamenRepository.Examen> examens) {
        String titre = genre == ExamenRepository.Genre.ANALYSE ? "Demande d'Analyse" : "Demande d'Imagerie";
        MiseEnPage m = cadreDoc.mise(genre == ExamenRepository.Genre.ANALYSE ? "ANALYSE" : "IMAGERIE");
        return pdf(cadreDoc.entete(), m, m.hautPt(cadreDoc.margeHaut()), m.basPt(50f), m.gauchePt(30f), m.droitePt(30f), doc -> {
            Rendu r = new Rendu(m, doc);
            Paragraph pTitre = r.style(new Paragraph(titre).setTextAlignment(TextAlignment.CENTER), "TITRE", TITRE);
            Paragraph pDate = r.style(new Paragraph(cadreDoc.faitLe(date)).setTextAlignment(TextAlignment.RIGHT), "DATE",
                    cadreDoc.ville() == null ? TITRE : TEXTE);
            if (!m.place("TITRE") && !m.place("DATE") && m.visible("TITRE") && m.visible("DATE")) {
                // disposition du bureau : titre et date sur une même ligne
                Table tete = new Table(UnitValue.createPercentArray(new float[]{1, 1})).useAllAvailableWidth();
                tete.addCell(new Cell().add(pTitre).setBorder(Border.NO_BORDER).setVerticalAlignment(VerticalAlignment.MIDDLE));
                tete.addCell(new Cell().add(pDate).setBorder(Border.NO_BORDER).setVerticalAlignment(VerticalAlignment.MIDDLE));
                doc.add(tete);
            } else {
                r.ajouter("TITRE", pTitre);
                r.ajouter("DATE", pDate);
            }
            doc.add(new Paragraph("\n").setFontSize(12f));
            r.ajouter("PATIENT", r.style(TexteArabe.paragraphe(nom + " " + prenom, doc.getPdfDocument()).setMarginLeft(85.04f), "PATIENT", TITRE));
            doc.add(new Paragraph("\n").setFontSize(DEMANDE));
            r.ajouter("CONSIGNE", r.style(new Paragraph("Faire s'il vous plaît :").setMarginLeft(10).setMarginBottom(6), "CONSIGNE", TITRE));
            float tExa = m.taille("EXAMEN");
            int n = 1;
            for (ExamenRepository.Examen e : examens) {
                // Code s'il existe, sinon le nom : comme formatAnalyseDisplay du bureau
                String intitule = e.code() != null && !e.code().isBlank() ? e.code() : e.intitule();
                Text libelle = new Text(intitule).setFontSize(tExa);
                if (m.gras("EXAMEN")) libelle.setBold();
                Paragraph ligne = new Paragraph()
                        .add(new Text(n++ + ". ").setFontSize(tExa).setBold().setFontColor(VERT))
                        .add(libelle);
                if (e.description() != null && !e.description().isBlank()) {
                    ligne.add(new Text("  (" + e.description().strip() + ")").setFontSize(Math.max(6f, tExa - 4)).setItalic().setFontColor(ARDOISE));
                }
                doc.add(ligne.setMarginLeft(10).setMarginBottom(5));
            }
            doc.add(new Paragraph("\n").setFontSize(TITRE));
            float tSig = m.taille("SIGNATURE");
            Div bloc = new Div().setKeepTogether(true);
            bloc.add(new Paragraph("Signature du médecin : _____________________\n\n").setTextAlignment(TextAlignment.RIGHT).setFontSize(tSig));
            bloc.add(new Paragraph("[Cachet du médecin]").setTextAlignment(TextAlignment.RIGHT).setFontSize(tSig));
            r.ajouter("SIGNATURE", bloc);
            r.terminer();
        });
    }
}

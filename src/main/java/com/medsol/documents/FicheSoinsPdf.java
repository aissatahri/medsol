package com.medsol.documents;

import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.pdf.PdfDocument;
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

import static com.medsol.documents.PdfCommun.*;

/** Fiche de soins du patient (A4). */
final class FicheSoinsPdf {

    private FicheSoinsPdf() {}

    /** Fiche de soins (generateFicheSoinsPdf du bureau) : A4, bandeau de titre, un bloc par consultation. */
    static byte[] creer(FicheSoins f) {
        DeviceRgb bleu = new DeviceRgb(0, 0, 255);
        DeviceRgb rouge = new DeviceRgb(200, 0, 0);
        DeviceRgb bleuFonce = new DeviceRgb(21, 67, 136);
        float t = 11f;
        return a4(null, null, 24, 36, 40, 36, doc -> {
            Table bandeau = new Table(UnitValue.createPercentArray(new float[]{1, 2, 1})).useAllAvailableWidth()
                    .setBackgroundColor(new DeviceRgb(232, 240, 252)).setBorder(Border.NO_BORDER)
                    .setBorderBottom(new SolidBorder(bleuFonce, 2f)).setMarginBottom(10);
            bandeau.addCell(new Cell().setBorder(Border.NO_BORDER));
            bandeau.addCell(new Cell().add(new Paragraph("FICHE DE SOINS").setBold().setFontSize(TITRE + 4).setFontColor(bleuFonce)
                            .setCharacterSpacing(2f).setTextAlignment(TextAlignment.CENTER).setMargin(0))
                    .setBorder(Border.NO_BORDER).setVerticalAlignment(VerticalAlignment.MIDDLE).setPaddingTop(8).setPaddingBottom(8));
            bandeau.addCell(new Cell().add(new Paragraph("Le " + f.dateEdition()).setFontSize(t - 1).setFontColor(bleuFonce)
                            .setTextAlignment(TextAlignment.RIGHT).setMargin(0))
                    .setBorder(Border.NO_BORDER).setVerticalAlignment(VerticalAlignment.MIDDLE).setPaddingRight(8));
            doc.add(bandeau);
            if (!f.datePremiere().isEmpty()) {
                doc.add(new Paragraph().add(new Text("Date de première consultation : ").setBold().setFontColor(bleu))
                        .add(new Text(f.datePremiere())).setFontSize(t).setMarginBottom(6));
            }
            Table info = new Table(UnitValue.createPercentArray(new float[]{1, 1})).useAllAvailableWidth();
            for (FicheSoins.Champ c : f.identite()) info.addCell(etiquette(c.label(), c.valeur(), bleu, t, doc.getPdfDocument()));
            if (f.identite().size() % 2 == 1) info.addCell(new Cell().setBorder(Border.NO_BORDER));
            doc.add(info.setMarginBottom(8));
            doc.add(rubrique("Motif de consultation :", f.motif(), bleu, t));
            doc.add(rubrique("ATCD :", f.antecedents(), bleu, t));
            doc.add(rubrique("Traitement en cours :", f.traitementEnCours(), bleu, t));
            for (FicheSoins.Bloc b : f.blocs()) {
                Div bloc = new Div().setMarginTop(10).setBorderTop(new SolidBorder(new DeviceRgb(150, 150, 150), 0.8f)).setPaddingTop(6);
                bloc.add(new Paragraph(b.titre()).setBold().setFontSize(t + 1).setFontColor(bleu).setMarginBottom(4));
                for (FicheSoins.Section s : b.sections()) {
                    if (s.estGrille()) {
                        bloc.add(new Paragraph(s.label()).setBold().setFontSize(t).setFontColor(rouge).setMarginBottom(2));
                        Table g = new Table(UnitValue.createPercentArray(new float[]{1, 1, 1, 1})).useAllAvailableWidth();
                        for (FicheSoins.Champ c : s.grille()) g.addCell(etiquette(c.label(), c.valeur(), rouge, t, doc.getPdfDocument()));
                        for (int reste = (4 - s.grille().size() % 4) % 4; reste > 0; reste--) g.addCell(new Cell().setBorder(Border.NO_BORDER));
                        bloc.add(g.setMarginBottom(6));
                    } else {
                        bloc.add(rubrique(s.label(), s.texte(), s.rouge() ? rouge : bleu, t));
                    }
                }
                doc.add(bloc);
            }
        });
    }

    private static Cell etiquette(String label, String valeur, DeviceRgb couleur, float taille, PdfDocument pdf) {
        return new Cell().add(TexteArabe.ajouter(new Paragraph().add(new Text(label).setBold().setFontColor(couleur)), " " + texte(valeur), pdf)
                .setFontSize(taille)).setBorder(Border.NO_BORDER);
    }

    private static Paragraph rubrique(String label, String valeur, DeviceRgb couleur, float taille) {
        Paragraph p = new Paragraph().add(new Text(label).setBold().setFontColor(couleur)).add(new Text("\n")).setFontSize(taille);
        if (valeur != null && !valeur.isBlank()) p.add(new Text(valeur));
        return p.setMarginBottom(8);
    }
}

package com.medsol.documents;

import com.itextpdf.io.font.constants.StandardFonts;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.events.PdfDocumentEvent;
import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.geom.Rectangle;
import com.itextpdf.kernel.pdf.canvas.PdfCanvas;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfPage;
import com.itextpdf.kernel.pdf.PdfViewerPreferences;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.borders.Border;
import com.itextpdf.layout.borders.SolidBorder;
import com.itextpdf.layout.Canvas;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.element.Text;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.UnitValue;
import com.itextpdf.layout.properties.VerticalAlignment;
import com.medsol.documents.DocumentsPdf.EnTete;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Mise en page commune des documents imprimés : couleurs et tailles du bureau, formats A5 (feuille préimprimée) et A4,
 * en-tête du médecin, police choisie et réglages d'impression du cabinet (Rendu).
 */
final class PdfCommun {

    private PdfCommun() {}

    static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    static final DeviceRgb VERT = new DeviceRgb(22, 160, 133);
    static final DeviceRgb BLEU = new DeviceRgb(52, 152, 219);
    static final DeviceRgb JAUNE = new DeviceRgb(241, 196, 15);
    static final DeviceRgb ARDOISE = new DeviceRgb(52, 73, 94);
    static final DeviceRgb FOND_PATIENT = new DeviceRgb(240, 248, 255);

    /** Tailles par défaut du bureau (titre 16, texte 12, demande 8). */
    static final float TITRE = 16f;
    static final float TEXTE = 12f;
    static final float DEMANDE = 8f;

    static byte[] a4(EnTete entete, MiseEnPage mise, float haut, float droite, float bas, float gauche, Contenu contenu) {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        try (PdfDocument pdf = new PdfDocument(new PdfWriter(sortie)); Document doc = new Document(pdf, PageSize.A4, false)) {
            if (entete != null) enTete(pdf, entete, haut, gauche, 11f);
            doc.setMargins(haut, droite, bas, gauche);
            doc.setFont(police(mise, false));
            contenu.remplir(doc);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return sortie.toByteArray();
    }

    /** Police du document : Helvetica (par défaut), Times ou Courier ; toutes contiennent les accents français. */
    static PdfFont police(MiseEnPage mise, boolean gras) throws IOException {
        String p = mise == null || mise.police() == null ? "HELVETICA" : mise.police();
        return PdfFontFactory.createFont(switch (p) {
            case "TIMES" -> gras ? StandardFonts.TIMES_BOLD : StandardFonts.TIMES_ROMAN;
            case "COURIER" -> gras ? StandardFonts.COURIER_BOLD : StandardFonts.COURIER;
            default -> gras ? StandardFonts.HELVETICA_BOLD : StandardFonts.HELVETICA;
        });
    }

    /**
     * Applique les réglages d'impression pendant la construction d'un document : taille et gras des éléments, éléments
     * masqués, et éléments placés à une position fixe (x, y en mm depuis le coin haut-gauche), dessinés en fin de
     * document sur la première page au lieu de suivre le texte. Grille de calage en mm pour l'aperçu.
     */
    static final class Rendu {
        private final MiseEnPage m;
        private final Document doc;
        private final List<Object[]> places = new java.util.ArrayList<>();

        Rendu(MiseEnPage m, Document doc) { this.m = m; this.doc = doc; }

        /** Taille (réglée, sinon celle du code) et gras de l'élément. */
        <T extends com.itextpdf.layout.element.AbstractElement<T>> T style(T e, String cle, float tailleParDefaut) {
            e.setFontSize(m.taille(cle, tailleParDefaut));
            if (m.gras(cle)) e.setBold();
            return e;
        }

        /** Ajoute l'élément au fil du texte, ou le met de côté s'il est placé ; rien s'il est masqué. */
        void ajouter(String cle, com.itextpdf.layout.element.IBlockElement e) {
            if (!m.visible(cle)) return;
            if (m.place(cle)) places.add(new Object[]{cle, e});
            else doc.add(e);
        }

        /** Dessine les éléments placés sur la première page, puis la grille de calage si demandée. */
        void terminer() throws IOException {
            PdfDocument pdf = doc.getPdfDocument();
            if (pdf.getNumberOfPages() == 0) pdf.addNewPage();
            com.itextpdf.kernel.pdf.PdfPage page = pdf.getPage(1);
            Rectangle t = page.getPageSize();
            for (Object[] p : places) {
                MiseEnPage.Element el = m.element((String) p[0]);
                float x = MiseEnPage.pt(el.x()), y = MiseEnPage.pt(el.y());
                float largeur = Math.max(40f, t.getWidth() - x - Math.min(doc.getRightMargin(), 20f));
                com.itextpdf.layout.element.IBlockElement e = (com.itextpdf.layout.element.IBlockElement) p[1];
                if (e instanceof com.itextpdf.layout.element.BlockElement<?> b) {
                    b.setMarginTop(0);
                    b.setMarginLeft(0);
                    b.setMarginRight(0);
                    b.setTextAlignment(TextAlignment.LEFT);
                }
                // état graphique isolé (q … Q) : couleurs et police ne débordent pas sur le reste de la page
                PdfCanvas fond = new PdfCanvas(page.newContentStreamAfter(), page.getResources(), pdf);
                fond.saveState();
                try (Canvas c = new Canvas(fond, new Rectangle(x, 0, largeur, Math.max(1f, t.getHeight() - y)))) {
                    c.setFont(police(m, false));
                    c.add(e);
                }
                fond.restoreState();
            }
            if (m.grille()) grille(pdf, page);
        }

        /** Grille de calage : un trait tous les 5 mm, plus marqué tous les 10 mm, numéroté en mm depuis le haut-gauche. */
        private static void grille(PdfDocument pdf, com.itextpdf.kernel.pdf.PdfPage page) throws IOException {
            Rectangle t = page.getPageSize();
            // sous le texte (flux placé avant), dans un état graphique isolé
            PdfCanvas c = new PdfCanvas(page.newContentStreamBefore(), page.getResources(), pdf);
            c.saveState();
            PdfFont f = PdfFontFactory.createFont(StandardFonts.HELVETICA);
            for (int mm = 5; MiseEnPage.pt(mm) < t.getWidth(); mm += 5) {
                float x = MiseEnPage.pt(mm);
                c.setStrokeColor(mm % 10 == 0 ? new DeviceRgb(150, 180, 230) : new DeviceRgb(215, 225, 242)).setLineWidth(mm % 10 == 0 ? 0.5f : 0.3f)
                        .moveTo(x, 0).lineTo(x, t.getHeight()).stroke();
                if (mm % 10 == 0) c.beginText().setFontAndSize(f, 5).setFillColor(new DeviceRgb(60, 100, 180))
                        .moveText(x + 1, t.getHeight() - 7).showText(String.valueOf(mm)).endText();
            }
            for (int mm = 5; MiseEnPage.pt(mm) < t.getHeight(); mm += 5) {
                float y = t.getHeight() - MiseEnPage.pt(mm);
                c.setStrokeColor(mm % 10 == 0 ? new DeviceRgb(150, 180, 230) : new DeviceRgb(215, 225, 242)).setLineWidth(mm % 10 == 0 ? 0.5f : 0.3f)
                        .moveTo(0, y).lineTo(t.getWidth(), y).stroke();
                if (mm % 10 == 0) c.beginText().setFontAndSize(f, 5).setFillColor(new DeviceRgb(60, 100, 180))
                        .moveText(1.5f, y + 1).showText(String.valueOf(mm)).endText();
            }
            c.restoreState();
        }
    }

    @FunctionalInterface
    interface Contenu {
        void remplir(Document doc) throws IOException;
    }

    /** A5 portrait, impression à 100 % (pas de mise à l'échelle) pour tomber juste sur la feuille préimprimée. */
    static byte[] pdf(EnTete entete, MiseEnPage mise, float margeHaut, float margeBas, float gauche, float droite, Contenu contenu) {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        try (PdfDocument pdf = new PdfDocument(new PdfWriter(sortie))) {
            pdf.setDefaultPageSize(PageSize.A5);
            if (entete != null) enTete(pdf, entete, margeHaut, 26f, 9f);
            PdfViewerPreferences preferences = new PdfViewerPreferences();
            preferences.setPrintScaling(PdfViewerPreferences.PdfViewerPreferencesConstants.NONE);
            pdf.getCatalog().setViewerPreferences(preferences);
            // immediateFlush = false : les éléments placés sont dessinés sur la première page une fois le texte posé
            try (Document doc = new Document(pdf, PageSize.A5, false)) {
                doc.setMargins(margeHaut, droite, margeBas, gauche);
                doc.setFont(police(mise, false));
                contenu.remplir(doc);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return sortie.toByteArray();
    }

    /**
     * Dessine l'en-tête du médecin dans la marge haute de chaque page : à gauche le médecin (nom, spécialité,
     * n° d'Ordre, INPE), à droite le cabinet (nom, adresse, téléphone), puis un filet.
     */
    static void enTete(PdfDocument pdf, EnTete e, float margeHaut, float cote, float taille) throws IOException {
        PdfFont normal = PdfFontFactory.createFont(StandardFonts.HELVETICA);
        PdfFont gras = PdfFontFactory.createFont(StandardFonts.HELVETICA_BOLD);
        PdfFont italique = PdfFontFactory.createFont(StandardFonts.HELVETICA_OBLIQUE);
        pdf.addEventHandler(PdfDocumentEvent.END_PAGE, ev -> {
            PdfPage page = ((PdfDocumentEvent) ev).getPage();
            Rectangle t = page.getPageSize();
            float hautZone = t.getTop() - 18f;
            float basZone = t.getTop() - margeHaut + 8f;
            Rectangle zone = new Rectangle(t.getLeft() + cote, basZone, t.getWidth() - 2 * cote, hautZone - basZone);
            Table tableau = new Table(UnitValue.createPercentArray(new float[]{3f, 2f})).setWidth(UnitValue.createPercentValue(100))
                    .setBorder(Border.NO_BORDER).setBorderBottom(new SolidBorder(VERT, 1.2f));
            Paragraph gauche = new Paragraph().setMultipliedLeading(1.15f).setMargin(0);
            if (!texte(e.medecin()).isEmpty()) gauche.add(new Text(e.medecin().strip()).setFont(gras).setFontSize(taille + 4).setFontColor(ARDOISE));
            if (!texte(e.specialite()).isEmpty()) gauche.add(new Text("\n" + e.specialite().strip()).setFont(italique).setFontSize(taille + 1).setFontColor(VERT));
            if (!texte(e.numeroOrdre()).isEmpty()) gauche.add(new Text("\nInscrit à l'Ordre n° " + e.numeroOrdre().strip()).setFont(normal).setFontSize(taille));
            if (!texte(e.identifiant()).isEmpty()) gauche.add(new Text("\n" + e.identifiant().strip()).setFont(normal).setFontSize(taille));
            Paragraph droite = new Paragraph().setMultipliedLeading(1.15f).setMargin(0).setTextAlignment(TextAlignment.RIGHT);
            boolean premier = true;
            for (String[] l : new String[][]{{e.cabinet(), "g"}, {e.adresse(), ""}, {texte(e.telephone()).isEmpty() ? null : "Tél. : " + e.telephone().strip(), ""}}) {
                if (texte(l[0]).isEmpty()) continue;
                droite.add(new Text((premier ? "" : "\n") + l[0].strip()).setFont(l[1].isEmpty() ? normal : gras).setFontSize(taille));
                premier = false;
            }
            tableau.addCell(new Cell().add(gauche).setBorder(Border.NO_BORDER).setPadding(0).setPaddingBottom(5));
            tableau.addCell(new Cell().add(droite).setBorder(Border.NO_BORDER).setPadding(0).setPaddingBottom(5).setVerticalAlignment(VerticalAlignment.BOTTOM));
            try (Canvas canvas = new Canvas(new PdfCanvas(page.newContentStreamAfter(), page.getResources(), pdf), zone)) {
                canvas.add(tableau);
            }
        });
    }

    static String texte(String s) { return s == null ? "" : s.strip(); }

    static String upper(String s) { return s == null ? "" : s.toUpperCase(Locale.FRENCH); }
}

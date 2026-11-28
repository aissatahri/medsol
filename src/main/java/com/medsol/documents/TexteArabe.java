package com.medsol.documents;

import com.itextpdf.io.font.FontProgram;
import com.itextpdf.io.font.FontProgramFactory;
import com.itextpdf.io.font.PdfEncodings;
import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Text;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.text.Bidi;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Arabe dans les PDF : nom d'un patient saisi en arabe (réservation en ligne par exemple). iText seul ne met pas
 * l'arabe en forme (module payant pdfCalligraph) : on choisit ici la forme de chaque lettre (isolée, finale, initiale,
 * médiane, ligatures lam-alif), on remet les passages arabes dans l'ordre d'affichage (java.text.Bidi) et on les écrit
 * avec Noto Naskh Arabic, intégrée au PDF. Un texte sans arabe est rendu exactement comme avant.
 */
final class TexteArabe {

    static final String POLICE = "/polices/NotoNaskhArabic-Regular.ttf";
    private static final byte[] OCTETS = charger();
    private static final FontProgram PROGRAMME = programme();
    /** Une police par document : iText ne partage pas un PdfFont entre deux PDF. */
    private static final Map<PdfDocument, PdfFont> POLICES = Collections.synchronizedMap(new WeakHashMap<>());

    /** Lettre → {forme isolée (formes de présentation B), nombre de formes : 1 sans liaison, 2 liée à droite, 4 des deux côtés}. */
    private static final Map<Character, int[]> FORMES = new HashMap<>();
    /** Lam + alif → ligature isolée (+1 : finale). */
    private static final Map<Character, Integer> LAM_ALIF = Map.of('آ', 0xFEF5, 'أ', 0xFEF7, 'إ', 0xFEF9, 'ا', 0xFEFB);
    private static final char LAM = 'ل', TATWEEL = 'ـ';

    static {
        forme(0x0621, 0xFE80, 1);
        int[][] lettres = {   // de alif madda (0622) à ghayn (063A), puis de fa (0641) à ya (064A)
                {0x0622, 2}, {0x0623, 2}, {0x0624, 2}, {0x0625, 2}, {0x0626, 4}, {0x0627, 2}, {0x0628, 4}, {0x0629, 2},
                {0x062A, 4}, {0x062B, 4}, {0x062C, 4}, {0x062D, 4}, {0x062E, 4}, {0x062F, 2}, {0x0630, 2}, {0x0631, 2},
                {0x0632, 2}, {0x0633, 4}, {0x0634, 4}, {0x0635, 4}, {0x0636, 4}, {0x0637, 4}, {0x0638, 4}, {0x0639, 4},
                {0x063A, 4}, {0x0641, 4}, {0x0642, 4}, {0x0643, 4}, {0x0644, 4}, {0x0645, 4}, {0x0646, 4}, {0x0647, 4},
                {0x0648, 2}, {0x0649, 2}, {0x064A, 4}};
        int suivante = 0xFE81;
        for (int[] l : lettres) {
            forme(l[0], suivante, l[1]);
            suivante += l[1];
        }
        // lettres parfois utilisées au Maroc (noms amazighs, emprunts) : pa, tcha, ja, va (ڤ), gaf (گ), kaf et ya persans
        forme(0x067E, 0xFB56, 4);
        forme(0x0686, 0xFB7A, 4);
        forme(0x0698, 0xFB8A, 2);
        forme(0x06A4, 0xFB6A, 4);
        forme(0x06A9, 0xFB8E, 4);
        forme(0x06AF, 0xFB92, 4);
        forme(0x06CC, 0xFBFC, 4);
    }

    private TexteArabe() {}

    private static void forme(int lettre, int isolee, int formes) { FORMES.put((char) lettre, new int[]{isolee, formes}); }

    private static byte[] charger() {
        try (InputStream in = TexteArabe.class.getResourceAsStream(POLICE)) {
            if (in == null) throw new IllegalStateException("Police arabe absente : " + POLICE);
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static FontProgram programme() {
        try {
            return FontProgramFactory.createFont(OCTETS);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** La police arabe a-t-elle ce caractère ? (sinon : police du document) */
    static boolean aLeGlyphe(char c) { return c == ' ' || PROGRAMME.getGlyph(c) != null; }

    /** Le texte contient-il de l'arabe ? */
    static boolean contient(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 0x0600 && c <= 0x06FF) || (c >= 0x0750 && c <= 0x077F) || (c >= 0xFB50 && c <= 0xFDFF) || (c >= 0xFE70 && c <= 0xFEFF)) return true;
        }
        return false;
    }

    /** Voyelles et signes : transparents pour la liaison des lettres. */
    private static boolean transparent(char c) { return (c >= 0x064B && c <= 0x065F) || c == 0x0670 || (c >= 0x06D6 && c <= 0x06ED); }

    /** La lettre se lie-t-elle à la suivante (à sa gauche) ? */
    private static boolean lieLaSuivante(char c) {
        int[] f = FORMES.get(c);
        return c == TATWEEL || (f != null && f[1] == 4);
    }

    /** La lettre accepte-t-elle d'être liée à la précédente (à sa droite) ? */
    private static boolean lieeALaPrecedente(char c) {
        int[] f = FORMES.get(c);
        return c == TATWEEL || (f != null && f[1] >= 2);
    }

    private static int voisin(String s, int i, int pas) {
        for (int k = i + pas; k >= 0 && k < s.length(); k += pas) if (!transparent(s.charAt(k))) return k;
        return -1;
    }

    /** Formes contextuelles des lettres, dans l'ordre logique (ordre de saisie). */
    static String former(String s) {
        StringBuilder r = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int[] f = FORMES.get(c);
            if (f == null) {
                r.append(c);
                continue;
            }
            int prec = voisin(s, i, -1), suiv = voisin(s, i, 1);
            boolean liePrec = f[1] >= 2 && prec >= 0 && lieLaSuivante(s.charAt(prec));
            if (c == LAM && suiv >= 0 && LAM_ALIF.containsKey(s.charAt(suiv))) {
                r.append((char) (LAM_ALIF.get(s.charAt(suiv)) + (liePrec ? 1 : 0)));
                for (int k = i + 1; k < suiv; k++) r.append(s.charAt(k));   // signes entre lam et alif
                i = suiv;
                continue;
            }
            boolean lieSuiv = f[1] == 4 && suiv >= 0 && lieeALaPrecedente(s.charAt(suiv));
            int decalage = f[1] == 4 ? (liePrec ? (lieSuiv ? 3 : 1) : (lieSuiv ? 2 : 0)) : (liePrec ? 1 : 0);
            r.append((char) (f[0] + decalage));
        }
        return r.toString();
    }

    /** Passage de texte dans l'ordre d'affichage (gauche à droite), avec ou sans la police arabe. */
    record Morceau(String texte, boolean arabe) {}

    /** Une ligne découpée en passages, mis en forme et rangés de gauche à droite. */
    static List<Morceau> morceaux(String ligne) {
        if (ligne.isEmpty()) return List.of();   // ligne vide (texte terminé par un saut de ligne) : Bidi la refuse
        Bidi b = new Bidi(ligne, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT);
        int n = b.getRunCount();
        byte[] niveaux = new byte[n];
        Morceau[] m = new Morceau[n];
        for (int i = 0; i < n; i++) {
            String t = ligne.substring(b.getRunStart(i), b.getRunLimit(i));
            niveaux[i] = (byte) b.getRunLevel(i);
            m[i] = new Morceau((niveaux[i] & 1) == 1 ? inverser(former(t)) : t, contient(t));
        }
        Bidi.reorderVisually(niveaux, 0, m, 0, n);
        return List.of(m);
    }

    /** Passage de droite à gauche écrit de gauche à droite : ordre inversé, parenthèses retournées. */
    private static String inverser(String s) {
        StringBuilder r = new StringBuilder(s.length());
        for (int i = s.length() - 1; i >= 0; i--) {
            char c = s.charAt(i);
            r.append(switch (c) {
                case '(' -> ')'; case ')' -> '(';
                case '[' -> ']'; case ']' -> '[';
                case '{' -> '}'; case '}' -> '{';
                case '<' -> '>'; case '>' -> '<';
                case '«' -> '»'; case '»' -> '«';
                default -> c;
            });
        }
        return r.toString();
    }

    /** Morceaux de texte iText ; un seul, inchangé, quand le texte ne contient pas d'arabe. */
    static List<Text> textes(String s, PdfDocument pdf) {
        if (!contient(s)) return List.of(new Text(s == null ? "" : s));
        List<Text> r = new ArrayList<>();
        String[] lignes = s.split("\n", -1);
        for (int l = 0; l < lignes.length; l++) {
            if (l > 0) r.add(new Text("\n"));
            for (Morceau m : morceaux(lignes[l])) {
                if (!m.arabe()) {
                    r.add(new Text(m.texte()));
                    continue;
                }
                // la police arabe n'a pas tous les signes (parenthèses…) : ceux-là restent dans la police du document
                String t = m.texte();
                int debut = 0;
                for (int i = 1; i <= t.length(); i++) {
                    if (i < t.length() && aLeGlyphe(t.charAt(i)) == aLeGlyphe(t.charAt(debut))) continue;
                    Text morceau = new Text(t.substring(debut, i));
                    if (aLeGlyphe(t.charAt(debut))) morceau.setFont(police(pdf));
                    r.add(morceau);
                    debut = i;
                }
            }
        }
        return r;
    }

    /** Comme {@code new Paragraph(s)}, avec l'arabe mis en forme. */
    static Paragraph paragraphe(String s, PdfDocument pdf) {
        if (!contient(s)) return new Paragraph(s);
        return ajouter(new Paragraph(), s, pdf);
    }

    /** Comme {@code p.add(s)}, avec l'arabe mis en forme. */
    static Paragraph ajouter(Paragraph p, String s, PdfDocument pdf) {
        for (Text t : textes(s, pdf)) p.add(t);
        return p;
    }

    static PdfFont police(PdfDocument pdf) {
        return POLICES.computeIfAbsent(pdf, d -> {
            try {
                return PdfFontFactory.createFont(OCTETS, PdfEncodings.IDENTITY_H, PdfFontFactory.EmbeddingStrategy.FORCE_EMBEDDED);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }
}

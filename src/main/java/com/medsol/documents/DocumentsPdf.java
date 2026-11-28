package com.medsol.documents;

import com.medsol.dossier.ExamenRepository;
import com.medsol.dossier.OrdonnanceRepository;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static com.medsol.documents.PdfCommun.JOUR;
import static com.medsol.documents.PdfCommun.texte;

/**
 * Documents imprimés, repris de DocumentsPdf de SGCM-Cardio Web (lui-même fidèle au PdfGenerator du bureau) :
 * A5, feuilles préimprimées du cabinet (marge haute de 140 pt pour l'en-tête imprimé), mêmes textes et couleurs.
 * Point d'entrée : chaque document a sa classe (OrdonnancePdf, DemandeExamensPdf, CertificatPdf, FicheSoinsPdf,
 * LettrePdf, CompteRenduPdf), la mise en page commune est dans PdfCommun.
 */
@Component
public class DocumentsPdf {

    public record ProchainRdv(LocalDate date, LocalTime heure) {}

    /**
     * En-tête imprimé par MedSol dans la marge haute (Maroc : nom du médecin, spécialité, n° d'inscription à l'Ordre,
     * INPE, adresse et téléphone du cabinet). Absent quand le cabinet imprime sur du papier à en-tête.
     */
    public record EnTete(String medecin, String specialite, String numeroOrdre, String identifiant,
                         String cabinet, String adresse, String telephone) {}

    /**
     * Mise en page commune : en-tête éventuel, ville du « Fait à …, le … » et réglages d'impression du cabinet
     * (Paramètres › Impression ; null : mise en page par défaut).
     */
    public record Cadre(EnTete entete, String ville, MiseEnPage mise) {
        public static final Cadre VIDE = new Cadre(null, null, null);

        public Cadre(EnTete entete, String ville) { this(entete, ville, null); }

        /** Réglages pour ce document (ceux du cabinet s'ils le concernent, sinon la mise en page par défaut). */
        MiseEnPage mise(String document) {
            return mise != null && document.equals(mise.document()) ? mise : MiseEnPage.defaut(document);
        }

        /** A5 : 140 pt laissés libres pour la feuille préimprimée, 112 pt quand MedSol imprime l'en-tête. */
        float margeHaut() { return entete == null ? 140f : 112f; }

        /** « Oujda, le 16/11/2026 », ou la date seule si la ville n'est pas renseignée. */
        String faitLe(LocalDate date) {
            return ville == null || ville.isBlank() ? date.format(JOUR) : ville.strip() + ", le " + date.format(JOUR);
        }
    }

    /** Ordonnance (ordonnance_*.pdf du bureau) ; {@code precisions} : âge, et poids de l'enfant (« 4 ans · 16 kg »). */
    public byte[] ordonnance(Cadre cadreDoc, String nom, String prenom, String precisions, LocalDate date,
                             List<OrdonnanceRepository.Ligne> lignes, ProchainRdv rdv) {
        return OrdonnancePdf.creer(cadreDoc, nom, prenom, precisions, date, lignes, rdv);
    }

    /** Demande d'analyses ou d'imagerie (demande_analyse_*.pdf / demande_imagerie_*.pdf du bureau). */
    public byte[] demande(Cadre cadreDoc, ExamenRepository.Genre genre, String nom, String prenom, LocalDate date, List<ExamenRepository.Examen> examens) {
        return DemandeExamensPdf.creer(cadreDoc, genre, nom, prenom, date, examens);
    }

    /** Certificat (generateGenericCertificat du bureau). */
    public byte[] certificat(Cadre cadreDoc, String titre, String contenu, String signatureMedecin, LocalDate date) {
        return CertificatPdf.creer(cadreDoc, titre, contenu, signatureMedecin, date);
    }

    /** Fiche de soins (generateFicheSoinsPdf du bureau) : A4, bandeau de titre, un bloc par consultation. */
    public byte[] ficheSoins(FicheSoins f) {
        return FicheSoinsPdf.creer(f);
    }

    /** Lettre de référence (generateLettreOrientationA4 du bureau) : A4, paragraphes séparés par une ligne vide. */
    public byte[] lettre(Cadre cadreDoc, String lieu, LocalDate date, String destinataire, String patient, LocalDate naissance, String contenu, String signature) {
        return LettrePdf.creer(cadreDoc, lieu, date, destinataire, patient, naissance, contenu, signature);
    }

    /** Compte rendu d'examen (generateCompteRenduETTPdf du bureau, généralisé aux spécialités) : A4. */
    public byte[] compteRendu(Cadre cadreDoc, String titre, String sousTitre, LocalDate date, String patient, LocalDate naissance, Integer age,
                              String contenu, String conclusion, String signature) {
        return CompteRenduPdf.creer(cadreDoc, titre, sousTitre, date, patient, naissance, age, contenu, conclusion, signature);
    }

    /** « Dr Karim Benali », sans doubler le titre si le nom du compte le contient déjà (« Dr. Benali », « Docteur Benali »). */
    public static String docteur(String nom) {
        return "Dr " + texte(nom).replaceFirst("(?i)^(dr\\.?|docteur)\\s+", "");
    }
}
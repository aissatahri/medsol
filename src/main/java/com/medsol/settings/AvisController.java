package com.medsol.settings;

import com.medsol.audit.AuditService;
import com.medsol.cabinet.CabinetService;
import com.medsol.security.MedsolUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Paramètres › Votre avis (médecin) : une note de 1 à 5 étoiles et un commentaire sur MedSol. Publié sur la page
 * d'accueil seulement si le médecin l'accepte et après validation par l'administrateur de la plateforme ; toute
 * modification le remet en attente (déclencheur avis_a_revoir, V26).
 */
@Controller
@RequestMapping("/settings/avis")
public class AvisController {

    public record Avis(int note, String commentaire, String nomAffiche, String ville, boolean accord, String statut) {}

    private final JdbcTemplate jdbc;
    private final CabinetService cabinets;
    private final AuditService audit;

    public AvisController(JdbcTemplate jdbc, CabinetService cabinets, AuditService audit) {
        this.jdbc = jdbc;
        this.cabinets = cabinets;
        this.audit = audit;
    }

    /** « Karim Benali » → « Dr Karim B. » : prénom et initiale du nom, proposé au médecin qui peut le changer. */
    static String nomPropose(String nomComplet) {
        String[] mots = com.medsol.documents.DocumentsPdf.docteur(nomComplet).substring(3).strip().split("\\s+");
        if (mots.length < 2 || mots[0].isBlank()) return "Dr " + String.join(" ", mots).strip();
        return "Dr " + mots[0] + " " + mots[mots.length - 1].substring(0, 1).toUpperCase() + ".";
    }

    @GetMapping
    public String page(@AuthenticationPrincipal MedsolUser user, Model model) {
        Avis a = jdbc.query("SELECT note, commentaire, nom_affiche, ville, accord_publication, statut FROM avis WHERE auteur_id = ?",
                (rs, i) -> new Avis(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), rs.getString(6)),
                user.id()).stream().findFirst().orElse(null);
        model.addAttribute("avis", a);
        model.addAttribute("nomPropose", a != null ? a.nomAffiche() : nomPropose(user.fullName()));
        model.addAttribute("villeProposee", a != null ? a.ville() : cabinets.current().villeDocuments());
        return "settings/avis";
    }

    @PostMapping
    public String enregistrer(@AuthenticationPrincipal MedsolUser user, @RequestParam(defaultValue = "0") int note,
                              @RequestParam(defaultValue = "") String commentaire, @RequestParam(defaultValue = "") String nomAffiche,
                              @RequestParam(defaultValue = "") String ville, @RequestParam(defaultValue = "false") boolean accord,
                              RedirectAttributes ra) {
        String c = commentaire.strip(), n = nomAffiche.strip(), v = ville.strip();
        String erreur = note < 1 || note > 5 ? "review.error.note"
                : c.length() < 20 || c.length() > 600 ? "review.error.comment"
                : n.length() < 2 || n.length() > 80 ? "review.error.name"
                : v.length() > 60 ? "review.error.city" : null;
        if (erreur != null) {
            ra.addFlashAttribute("error", erreur);
            return "redirect:/settings/avis";
        }
        int maj = jdbc.update("UPDATE avis SET note = ?, commentaire = ?, nom_affiche = ?, ville = ?, accord_publication = ? WHERE auteur_id = ?",
                note, c, n, v.isEmpty() ? null : v, accord, user.id());
        if (maj == 0) {
            jdbc.update("""
                    INSERT INTO avis (cabinet_id, auteur_id, note, commentaire, nom_affiche, ville, accord_publication)
                    VALUES (current_cabinet(), ?, ?, ?, ?, ?, ?)""", user.id(), note, c, n, v.isEmpty() ? null : v, accord);
        }
        audit.log(maj == 0 ? "AVIS_ENVOYE" : "AVIS_MODIFIE", "avis", user.id());
        ra.addFlashAttribute("done", "review.saved");
        return "redirect:/settings/avis";
    }

    @PostMapping("/supprimer")
    public String supprimer(@AuthenticationPrincipal MedsolUser user, RedirectAttributes ra) {
        if (jdbc.update("DELETE FROM avis WHERE auteur_id = ?", user.id()) > 0) audit.log("AVIS_SUPPRIME", "avis", user.id());
        ra.addFlashAttribute("done", "review.deleted");
        return "redirect:/settings/avis";
    }
}

-- Avis des médecins sur MedSol : laissés depuis leur compte (Paramètres › Votre avis), affichés sur la page d'accueil
-- seulement s'ils sont validés par l'administrateur de la plateforme ET si le médecin a accepté leur publication.
-- Un avis par compte ; toute modification par le médecin le remet en attente de validation.
CREATE TABLE avis (
    id                  uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    cabinet_id          uuid        NOT NULL REFERENCES cabinet(id) ON DELETE CASCADE,
    auteur_id           uuid        NOT NULL UNIQUE REFERENCES utilisateur(id) ON DELETE CASCADE,
    note                smallint    NOT NULL CHECK (note BETWEEN 1 AND 5),
    commentaire         text        NOT NULL CHECK (char_length(commentaire) BETWEEN 20 AND 600),
    nom_affiche         text        NOT NULL CHECK (char_length(nom_affiche) BETWEEN 2 AND 80),
    ville               text        CHECK (char_length(ville) <= 60),
    accord_publication  boolean     NOT NULL,
    statut              text        NOT NULL DEFAULT 'EN_ATTENTE' CHECK (statut IN ('EN_ATTENTE', 'PUBLIE', 'REFUSE')),
    cree_le             timestamptz NOT NULL DEFAULT now(),
    modifie_le          timestamptz NOT NULL DEFAULT now(),
    modere_le           timestamptz,
    modere_par          text
);
CREATE INDEX avis_publies_idx ON avis (modere_le DESC) WHERE statut = 'PUBLIE';

-- Texte, note ou accord modifiés : l'avis repart en validation (un avis publié ne change pas sans relecture)
CREATE FUNCTION avis_a_revoir() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.note, NEW.commentaire, NEW.nom_affiche, NEW.ville, NEW.accord_publication)
       IS DISTINCT FROM (OLD.note, OLD.commentaire, OLD.nom_affiche, OLD.ville, OLD.accord_publication) THEN
        NEW.statut := 'EN_ATTENTE';
        NEW.modere_le := NULL;
        NEW.modere_par := NULL;
        NEW.modifie_le := now();
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER avis_a_revoir BEFORE UPDATE ON avis FOR EACH ROW EXECUTE FUNCTION avis_a_revoir();

ALTER TABLE avis ENABLE ROW LEVEL SECURITY;
ALTER TABLE avis FORCE ROW LEVEL SECURITY;
CREATE POLICY avis_iso ON avis USING (cabinet_id = current_cabinet()) WITH CHECK (cabinet_id = current_cabinet());
CREATE POLICY avis_plateforme ON avis TO medsol_plateforme USING (true) WITH CHECK (true);

-- Cabinet : écrire son avis, jamais le statut (validation réservée à la plateforme)
GRANT SELECT, DELETE ON avis TO medsol_app;
GRANT INSERT (cabinet_id, auteur_id, note, commentaire, nom_affiche, ville, accord_publication) ON avis TO medsol_app;
GRANT UPDATE (note, commentaire, nom_affiche, ville, accord_publication) ON avis TO medsol_app;
-- Plateforme : lire (validation, page d'accueil) et valider, jamais réécrire le texte d'un médecin
GRANT SELECT ON avis TO medsol_plateforme;
GRANT UPDATE (statut, modere_le, modere_par) ON avis TO medsol_plateforme;

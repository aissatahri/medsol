-- Isolation des cabinets, étape 1 : l'application ne se connecte plus avec le propriétaire du schéma.
--   medsol_app        : connexions des cabinets (RLS : seulement le cabinet courant)
--   medsol_plateforme : espace administrateur, tâches planifiées, réservation publique, jetons (RLS : politiques
--                       explicites ci-dessous, seulement sur les tables et colonnes dont il a besoin)
--   propriétaire      : migrations Flyway et fonctions SECURITY DEFINER uniquement
-- Les deux rôles de connexion (LOGIN, mot de passe) sont créés par le déploiement (installer.sh, ou RolesConnexion
-- au démarrage quand Flyway se connecte en super-utilisateur) ; ici, seulement les droits et les politiques.

DO $$
BEGIN
    -- Avec FORCE, un propriétaire sans BYPASSRLS ne trouverait plus aucun compte dans les fonctions de connexion
    IF NOT (SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname = current_user) THEN
        RAISE EXCEPTION 'Le propriétaire % doit avoir BYPASSRLS (ALTER ROLE % BYPASSRLS, en tant que postgres)',
            current_user, current_user;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'medsol_plateforme') THEN
        CREATE ROLE medsol_plateforme NOLOGIN;
    END IF;
END $$;

-- 1. FORCE ROW LEVEL SECURITY sur le cabinet et sur toutes les tables qui ont une colonne cabinet_id
--    (y compris abonnement_rappel et essai_email, jusqu'ici sans RLS)
DO $$
DECLARE t text;
BEGIN
    FOR t IN SELECT c.relname FROM pg_class c JOIN pg_attribute a ON a.attrelid = c.oid
             WHERE c.relnamespace = 'public'::regnamespace AND c.relkind = 'r'
               AND a.attname = 'cabinet_id' AND NOT a.attisdropped
             UNION SELECT 'cabinet' LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    END LOOP;
END $$;

-- 2. Sous-clés des constantes : sans RLS et modifiables par tous les cabinets. Elles suivent désormais leur
--    constante (visible seulement si la constante l'est) et sont en lecture seule pour les cabinets.
ALTER TABLE type_constante_cle ENABLE ROW LEVEL SECURITY;
ALTER TABLE type_constante_cle FORCE ROW LEVEL SECURITY;
CREATE POLICY type_constante_cle_lecture ON type_constante_cle FOR SELECT
    USING (EXISTS (SELECT 1 FROM type_constante t WHERE t.id = type_constante_id));
REVOKE INSERT, UPDATE, DELETE ON type_constante_cle FROM medsol_app;

-- 3. Rôle plateforme : une politique « toutes lignes » par table utilisée ; les droits limitent les commandes.
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['cabinet','utilisateur','patient','rendez_vous','abonnement','paiement_abonnement',
                             'abonnement_rappel','essai_email','rdv_rappel','rdv_journal','reservation','disponibilite',
                             'journal_audit'] LOOP
        EXECUTE format('CREATE POLICY %I ON %I TO medsol_plateforme USING (true) WITH CHECK (true)', t || '_plateforme', t);
    END LOOP;
END $$;

GRANT USAGE ON SCHEMA public TO medsol_plateforme;
GRANT SELECT ON specialite, formule TO medsol_plateforme;
GRANT SELECT, INSERT, UPDATE ON formule_prix, plateforme_compteur TO medsol_plateforme;
GRANT SELECT, INSERT, UPDATE, DELETE ON plateforme_reglage, code_secours TO medsol_plateforme;
GRANT SELECT, INSERT, UPDATE ON jeton TO medsol_plateforme;

GRANT SELECT ON cabinet TO medsol_plateforme;
GRANT UPDATE (interne, parrain_id, tarif_fondateur, parrainage_recompense_le) ON cabinet TO medsol_plateforme;
GRANT SELECT, UPDATE ON abonnement TO medsol_plateforme;
GRANT SELECT, INSERT ON paiement_abonnement, abonnement_rappel, essai_email, rdv_journal TO medsol_plateforme;
GRANT SELECT, INSERT, DELETE ON rdv_rappel TO medsol_plateforme;
GRANT SELECT, INSERT, UPDATE ON reservation TO medsol_plateforme;
GRANT SELECT ON disponibilite TO medsol_plateforme;
GRANT INSERT ON journal_audit TO medsol_plateforme;

-- Données des patients : seulement ce qu'il faut pour les rappels de rendez-vous (prénom et coordonnées),
-- ni nom, ni identifiant national, ni données médicales
GRANT SELECT (id, cabinet_id, prenom, email, telephone) ON patient TO medsol_plateforme;
GRANT SELECT (id, cabinet_id, patient_id, debut, fin, statut) ON rendez_vous TO medsol_plateforme;
GRANT UPDATE (statut) ON rendez_vous TO medsol_plateforme;

-- Comptes : tout sauf le mot de passe en lecture ; en écriture, double authentification, sessions et mot de passe
DO $$
BEGIN
    EXECUTE (SELECT format('GRANT SELECT (%s) ON utilisateur TO medsol_plateforme', string_agg(quote_ident(attname), ', '))
             FROM pg_attribute WHERE attrelid = 'utilisateur'::regclass AND attnum > 0 AND NOT attisdropped
               AND attname <> 'mot_de_passe');
END $$;
GRANT UPDATE (totp_secret, totp_actif, totp_dernier_pas, version_session, mot_de_passe, echecs, bloque_jusqua)
    ON utilisateur TO medsol_plateforme;

GRANT USAGE ON ALL SEQUENCES IN SCHEMA public TO medsol_plateforme;

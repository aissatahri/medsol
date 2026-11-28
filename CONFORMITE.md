# Protection des données (loi 09-08, RGPD) : plan

Plan proposé, **rien n'est encore implémenté**. Quatre chantiers : effacement d'un patient sur demande, durées de
conservation, chiffrement des fichiers joints, journal d'audit consultable par le médecin. Pour chacun : ce qui existe,
ce qui est proposé, la technique (nouvelles migrations à partir de V26 ; aucune nouvelle dépendance) et les tests.

Les points juridiques marqués **[à valider]** sont des hypothèses de travail, à confirmer par un juriste, l'Ordre
des médecins ou la CNDP avant de les inscrire dans le code ou dans les pages juridiques.

## Rôles et cadre

- Le **médecin** est responsable du traitement (loi 09-08) ; MedSol est **sous-traitant** (accord de sous-traitance
  accepté à l'inscription). Les demandes des patients (accès, rectification, opposition, suppression) sont adressées
  au cabinet ; MedSol fournit les outils pour y répondre.
- Données de santé : données sensibles (art. 21 de la loi 09-08), formalités CNDP accomplies par le cabinet, y compris
  pour l'hébergement hors du Maroc (Hetzner, Union européenne) **[à valider : pièces à fournir au cabinet pour sa
  demande, à préparer en même temps que ce plan]**.
- Déjà en place : RLS forcée et rôles sans contournement (étape 1), journal des accès en ajout seul, export du
  dossier d'un patient (`/patients/{id}/export`), archivage, sauvegardes chiffrées conservées 30 jours.

## 1. Effacement définitif d'un patient sur demande

**Aujourd'hui** : un patient peut seulement être archivé (`patient.archive`). Une consultation signée est figée par un
déclencheur (`consultation_figee`, V3) : aucune suppression possible, même par l'application.

**Tension à trancher** : le droit à la suppression s'oppose aux obligations de conservation du dossier médical
(responsabilité du médecin) et des pièces comptables. Proposition : l'effacement est **une décision du médecin**,
jamais automatique ; l'écran affiche ce qui sera effacé et ce qui sera seulement anonymisé ; un refus motivé reste
possible (le motif est noté au journal). **[à valider : liste de ce qui peut être effacé et dans quel délai]**

**Parcours (médecin uniquement)**

1. Fiche patient › « Effacer définitivement » : nombre de consultations, ordonnances, fichiers, rendez-vous, factures.
2. Proposition d'abord d'exporter le dossier (copie remise au patient : droit d'accès).
3. Motif, date et référence de la demande ; confirmation en retapant le nom du patient, et code de double
   authentification si elle est activée.
4. Effacement immédiat ; message de confirmation avec la date, à remettre au patient.

**Ce qui est effacé** : identité et coordonnées, antécédents, allergies, consultations (même signées), constantes,
champs cliniques, ordonnances, examens, courriers et comptes rendus, fichiers joints, rendez-vous, rappels, demandes
de réservation en ligne, salle d'attente, mentions du patient dans la messagerie du cabinet (`[[patient:id|NOM]]`).

**Ce qui est conservé, anonymisé** : la ligne `patient` devient une « pierre tombale » (`nom = 'Patient effacé'`,
tous les autres champs vides, `efface_le`, `efface_motif`) pour garder l'intégrité des **factures et versements**
(montants, numéros, dates : pièces comptables) et du **journal d'audit** (qui ne contient que des identifiants).

**Technique**

- Migration V26 : colonnes `efface_le`, `efface_motif` sur `patient` ; table `effacement` (patient, cabinet, date,
  motif, auteur) ; fonction `effacer_patient(patient uuid, motif text)` `SECURITY DEFINER` appartenant au
  propriétaire, qui vérifie que le patient appartient à `current_cabinet()`, puis efface et anonymise dans une seule
  transaction. Seule cette fonction lève le gel des consultations signées : nouvelle version de
  `consultation_figee()` (dans V26, sans toucher V3) qui laisse passer la suppression quand la variable de session
  `app.effacement` est posée par la fonction.
- `EXECUTE` de la fonction accordé à `medsol_app` seulement ; contrôleur réservé au rôle MEDECIN ; journal :
  `EFFACEMENT_PATIENT` avec le motif.
- **Sauvegardes** : les données effacées restent dans les sauvegardes chiffrées jusqu'à 30 jours (et dans la copie
  hors serveur). Après une restauration, `restaurer.sh` rejoue la table `effacement` (gardée à part, dans un fichier
  joint à chaque sauvegarde) pour ré-effacer les patients effacés après la date de la sauvegarde. À écrire dans la
  politique de confidentialité.

**Tests** : après effacement, aucune colonne texte d'aucune table ne contient le nom ni le téléphone du patient
(parcours automatique de toutes les tables, comme `TenantIsolationTest`) ; les totaux de caisse et les factures sont
inchangés ; une assistante et un autre cabinet ne peuvent pas effacer ; le gel des consultations signées reste actif
hors effacement ; une restauration suivie du rejeu ré-efface le patient.

## 2. Durées de conservation

**Aujourd'hui** : rien n'est jamais supprimé automatiquement, sauf les sauvegardes (30 jours). Les pages juridiques
promettent la suppression des données d'un cabinet 90 jours après la résiliation : ce n'est pas encore outillé.

**Proposition** (durées réglables, valeurs par défaut **[à valider]**) :

| Données | Durée proposée | Au terme |
|---|---|---|
| Dossier médical | 20 ans après la dernière consultation, réglable par le cabinet | liste « à revoir » proposée au médecin, qui efface ou prolonge (jamais automatique) |
| Factures, versements, clôtures de caisse | 10 ans (pièces comptables) | anonymisation du nom du patient |
| Demandes de rendez-vous en ligne refusées ou annulées | 6 mois | suppression automatique |
| Rappels envoyés, jetons expirés, tentatives de connexion | 3 mois | suppression automatique |
| Journal d'audit | 6 ans | suppression automatique des lignes plus anciennes |
| Cabinet résilié | 90 jours après la fin (déjà promis) | export proposé, puis suppression complète |

**Technique** : migration V27 (réglage `conservation_dossier_annees` par cabinet, index sur la date de dernière
activité) ; tâche planifiée nocturne dans le planificateur existant (`medsol.taches`) : purges automatiques des
données techniques, liste « dossiers à revoir » pour le médecin, suppression des cabinets résiliés depuis 90 jours
(fonction propriétaire dédiée, journalisée côté plateforme). Paramètres › Confidentialité : durées en vigueur.

**Tests** : chaque purge ne touche que les lignes échues et que celles de leur catégorie ; un dossier échu n'est
jamais effacé sans décision du médecin ; un cabinet résilié depuis 89 jours est intact, à 90 jours il a disparu.

## 3. Chiffrement des fichiers joints

**Aujourd'hui** : contenu en clair dans `fichier.contenu` (bytea), protégé par la RLS et par le chiffrement des
sauvegardes. Un accès direct au disque ou à la base (copie volée, accès d'hébergeur) donne les fichiers en clair.

**Proposition** : chiffrement dans l'application, **AES-256-GCM**, avec la classe `Chiffrement` déjà utilisée pour la
double authentification (aucune nouvelle dépendance).

- Une **clé par cabinet**, tirée au hasard, stockée chiffrée par la clé maître `MEDSOL_ENCRYPTION_KEY` (table
  `cabinet_cle`). Changer la clé maître ne demande que de rechiffrer ces clés, pas les fichiers.
- Chaque fichier : nonce aléatoire + contenu chiffré + étiquette ; **données associées = id du fichier et du cabinet**,
  pour qu'un contenu recopié dans une autre ligne ou un autre cabinet soit refusé au déchiffrement.
- Migration V28 : colonne `chiffrement smallint` (0 = en clair, 1 = AES-GCM v1). Lecture des deux formats pendant la
  transition ; tâche de reprise par lots (idempotente, reprenable) qui chiffre les fichiers existants.
- Limite à connaître : les clés de cabinet sont dans la base, donc dans les sauvegardes ; le « crypto-effacement »
  (effacer une clé pour rendre illisibles les copies en sauvegarde) n'est pas obtenu par ce plan. Il demanderait de
  sauvegarder les clés à part.
- **Perte de la clé maître = perte de tous les fichiers** : déjà signalé dans DEPLOIEMENT.md pour la double
  authentification, à renforcer (coffre-fort hors serveur, test de restauration qui déchiffre un fichier).

**Tests** : le contenu en base ne contient plus l'en-tête du fichier (`%PDF`, JPEG…) ; téléchargement identique à
l'envoi ; contenu recopié dans une autre ligne : refusé ; anciens fichiers en clair encore lisibles puis chiffrés par
la reprise ; mauvaise clé maître : démarrage refusé plutôt que fichiers illisibles en silence.

## 4. Journal d'audit en lecture seule pour le médecin

**Aujourd'hui** : `journal_audit` est en ajout seul pour l'application (`SELECT, INSERT`, aucune modification ni
suppression) ; le médecin le consulte et le filtre dans Paramètres › Journal. Le propriétaire de la base (et donc
une personne ayant accès au serveur) peut encore le modifier sans que cela se voie.

**Proposition**

- **Infalsifiable en pratique** (migration V29) : déclencheur qui refuse toute modification et toute suppression,
  sauf la purge de conservation (§ 2) et la suppression d'un cabinet résilié ; **chaînage** : chaque ligne porte
  l'empreinte SHA-256 de la ligne précédente du même cabinet, et un bouton « Vérifier l'intégrité » recalcule la chaîne.
- **Onglet « Accès » du dossier patient** (médecin) : qui a consulté, imprimé, exporté ou modifié ce dossier, quand,
  depuis quelle adresse. Utile pour répondre à un patient qui demande qui a vu son dossier.
- **Export** du journal (CSV et PDF, période et patient au choix), lui-même noté au journal.
- **Actions de la plateforme visibles** : quand le support MedSol agit sur le cabinet (retrait de la double
  authentification, envoi des rappels), la ligne apparaît dans le journal du cabinet avec l'auteur « Support MedSol ».
- Libellés lisibles en français (« A ouvert le dossier », « A imprimé une ordonnance ») au lieu des codes techniques.
- Lecture seule : aucune action d'écriture sur ces écrans, réservés au rôle MEDECIN ; l'assistante n'y a pas accès.

**Tests** : `UPDATE` et `DELETE` refusés même au propriétaire hors purge ; une ligne modifiée en contournant le
déclencheur est détectée par la vérification ; l'onglet n'affiche que les lignes du patient et du cabinet ; une
assistante reçoit 403 ; l'export est journalisé.

## Ordre proposé

1. **Journal (§ 4)** : socle des trois autres (l'effacement et les purges doivent y être tracés).
2. **Chiffrement des fichiers (§ 3)** : indépendant du reste, risque le plus concret (fichiers en clair).
3. **Effacement d'un patient (§ 1)**, une fois la liste de ce qui peut être effacé validée.
4. **Conservation (§ 2)**, une fois les durées validées ; inclut la suppression des cabinets résiliés déjà promise.

Chaque chantier : une migration, ses tests, `mvn verify`, un commit, et la mise à jour des pages Confidentialité
et Sous-traitance si une promesse change.

## Questions à trancher avant de coder

1. Ce qui peut être effacé à la demande d'un patient, et ce que le médecin doit garder (dossier médical, factures).
2. Durées de conservation par défaut (tableau du § 2), et si le cabinet peut les raccourcir ou seulement les allonger.
3. Après effacement : la ligne « Patient effacé » dans les factures vous convient-elle, ou les factures doivent-elles
   garder le nom du patient pendant 10 ans ?
4. Faut-il un délai de rétractation (effacement programmé à J+30, annulable) plutôt qu'un effacement immédiat ?

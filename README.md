# MedSol

Logiciel de cabinet médical en ligne (SaaS), pensé pour le Maroc : rendez-vous et salle d'attente, dossier médical,
consultations, ordonnances et certificats imprimés, caisse et factures, prise de rendez-vous en ligne par les patients.
Plusieurs cabinets partagent une même base ; les données de chaque cabinet sont isolées par PostgreSQL (RLS).

- **Technique** : Java 21, Spring Boot 4, PostgreSQL 16 (Row-Level Security), Flyway, Thymeleaf + htmx, iText (PDF).
- **Langues** : interface du cabinet en français (anglais, espagnol) ; pages des patients aussi en arabe.
- **Architecture et choix** : [PLAN.md](PLAN.md). **Mise en production** : [DEPLOIEMENT.md](DEPLOIEMENT.md).
  **Protection des données (plan)** : [CONFORMITE.md](CONFORMITE.md).

## Lancer en local

Prérequis : JDK 21 et Maven 3.9. Pas besoin d'installer PostgreSQL : un PostgreSQL embarqué démarre avec
l'application (données dans `~/.medsol/pgdata`), avec des cabinets et des patients de démonstration, tous fictifs.

```sh
MEDSOL_EMBEDDED_PG=true mvn spring-boot:run              # Linux, macOS
```

```powershell
$env:MEDSOL_EMBEDDED_PG = "true"; mvn spring-boot:run    # Windows (PowerShell)
```

Puis ouvrir <http://localhost:8080>. Les comptes de démonstration (médecins et assistantes) sont listés dans
[DemoData.java](src/main/java/com/medsol/config/DemoData.java) ; `MEDSOL_DEMO=false` démarre sans eux.

Avec un PostgreSQL déjà installé, à la place de `MEDSOL_EMBEDDED_PG` : `MEDSOL_DB_URL`, `MEDSOL_DB_USER` /
`MEDSOL_DB_PASSWORD` (propriétaire du schéma, migrations), `MEDSOL_DB_APP_PASSWORD` et `MEDSOL_DB_PLATEFORME_PASSWORD`
(rôles de connexion de l'application, voir « Rôles de la base » dans [DEPLOIEMENT.md](DEPLOIEMENT.md)), et
`MEDSOL_ENCRYPTION_KEY` (`openssl rand -base64 32`). Le schéma est créé et mis à jour au démarrage (Flyway).

## Tests

```sh
mvn verify
```

Les tests sont rangés dans le paquet du module testé (`src/test/java/com/medsol/patient`, `dossier`, `caisse`,
`security`…), avec les outils communs dans `support`. Tous tournent sur un PostgreSQL embarqué jetable (rien à installer), dont l'isolation des cabinets
(`TenantIsolationTest`) et la présence de toutes les clés de traduction (`MessagesTest`). La même commande tourne à
chaque envoi sur GitHub ([.github/workflows/ci.yml](.github/workflows/ci.yml)), suivie de la construction des images Docker.

## Organisation du code

`src/main/java/com/medsol/` :

| Module | Contenu |
|---|---|
| `patient`, `dossier` | fiches patients, dossier médical, consultations, ordonnances, examens |
| `appointment`, `queue`, `reservation` | planning, salle d'attente, rappels, prise de rendez-vous en ligne |
| `documents` | PDF imprimés (ordonnances, certificats, lettres, factures) |
| `caisse` | caisse, factures, statistiques |
| `cabinet`, `settings`, `abonnement` | inscription, paramètres du cabinet, abonnements et espace Plateforme |
| `security`, `tenant`, `audit` | connexion, double authentification, cabinet courant (RLS), journal d'accès |
| `config`, `web` | sources de données, rôles de la base, langues, pages communes |

Migrations de la base : `src/main/resources/db/migration` (une migration existante n'est jamais modifiée : on en
ajoute une nouvelle).

# Lot 1 / 1i — Fichiers et pièces jointes

Branche `refonte/v3-1i-fichiers` (backend et front), créée le 22/12/2026 depuis `refonte/v3` (back `69a5121`, front `ed83e85`). Plan validé le 22/12 ; décisions D12 et §3.6 phase 1 de `lot-1-conception.md`, ligne F007.

> **Compte rendu en cours** : backend B1 à B3 écrits ; façades, migration 0055, scripts du prestataire et écrans à venir. Ce document est complété à chaque étape et au point d'arrêt (backend terminé).

### Résumé (provisoire)

1. Les fichiers passent des `byte[]` des documents Mongo à **GridFS** (même base, seau `fs`), avec une métadonnée par fichier dans **`fichiers`** (type reconnu par la signature, taille, sha256, propriétaire, catégorie, statut).
2. Le droit sur un fichier se déduit de son **propriétaire** (`ControleAccesFichier`), comme la route de flux d'avant 1i, avec en plus le périmètre et la règle de santé du justificatif.
3. Routes `/api/fichiers` pour les pièces libres (lister, lire, déposer, remplacer, retirer avec un motif) ; les routes de flux existantes restent en façade (B4).
4. Détection du type : `tika-core` **4.3.0** (décision du 22/12 : branche 4.x dès la V3, `outillage.md` §8).

## 2. Backend : ce qui a été fait

| Étape | Commit | Contenu |
|---|---|---|
| B0 | front `93125d7` | Branches ; `.gitignore` du front : `e2e-echec-passage-*/` |
| B1 à B3 | `5586cfe` (1 363 / 0) | `StockageFichiers` sur GridFS, `fichiers`, `CategorieFichier` et types admis, paramètre `fichiers.tailleMaxMo` (10 Mo, module « fichiers » lisible par tout compte connecté), `ControleAccesFichier`, `FichierService`, `/api/fichiers`, `CONSULTATION_FICHIER` au journal des accès, index `0116` (fichiers, `fs.files`, `fs.chunks`, avancé de B6 : sans lui, le premier dépôt crée seul les index de GridFS et `IndexesAttendusIT` les voit non déclarés) |
| B4 | `eded2f9` (commité sur une suite à 1 370 / 0, antérieure au point 12 ; vérifié ensuite par la suite à 1 373 / 0 de B5, voir ci-dessous) | Façades : les 12 emplacements qui ont une route écrivent dans GridFS seulement et lisent `fichierId` d'abord, les octets d'avant 1i ensuite (`FichierService.place`) ; réponse commune `ReponseFichier` (flux, `Content-Length`, nom échappé) ; `DELETE …/contrats/{id}/fichier` et `DELETE …/matieres-premieres/{id}/fiche-securite` remplacés par `POST …/retirer {motif}` (même droit) ; operationId et réponses binaires déclarés ; `TerrainExceptionHandler` traduit `FichierException`. Test `FacadesFichiersOctetParOctetIT` (11 routes, mêmes octets et en-têtes avant et après reprise, écriture nouvelle, remplacement, retrait, type refusé, signature, remplacement et retrait d'un élément non repris : copie unique au premier accès) |
| B5 | `c9cd1a8` (1 374 / 0) | `OrphelinsFichiersJob` (dimanche 03 h 30, Dakar ; `fichiers.orphelins.cron`) : retire les dépôts `fs.files` de plus de 7 jours qu'aucune métadonnée `fichiers` ne désigne (avec leurs morceaux), et les morceaux `fs.chunks` d'un dépôt inachevé de plus de 7 jours (date de l'identifiant) ; un fichier décrit n'est jamais retiré, quel que soit son statut ; chaque retrait au journal d'audit (`PURGE`, identifiant et taille). **Garde-fou** : les candidats sont d'abord repérés sans rien retirer ; au-delà de `fichiers.orphelins.seuil-alerte` (50 par défaut, dépôts et dépôts inachevés comptés ensemble), rien n'est retiré, une alerte part au journal applicatif (ERROR) et au journal d'audit (`ALERTE`, comptages seulement), et chaque passage la renouvelle jusqu'à l'intervention. Liste blanche D4 : classe ajoutée aux suppressions permanentes de `SuppressionsInterditesArchTest`, qui surveille désormais aussi `GridFsOperations`. Test `OrphelinsFichiersJobIT` (2 tests : retraits et traces ; garde-fou à 51 candidats, alerte renouvelée, retrait après seuil relevé). Avertissement MapStruct `fichierContratFichierId` traité (`ContratMapper` : cible ignorée, l'identifiant n'est posé que par le serveur) |

### Vérification de B4 (correction du 23/12)

B4 a été commité sur des résultats lus dans `build/test-results` qui étaient **ceux d'une suite antérieure au point 12** (1 370 / 0) : le lancement suivant, celui attendu à 1 372, s'était arrêté sur un manque de mémoire native de la JVM des tests (poste de 8 Go, tests ciblés lancés en même temps) et n'avait pas réécrit les résultats. Le commit `eded2f9` a ensuite été vérifié par la suite complète `--rerun-tasks` du 23/12 (B4 commité + B5) : **1 373 tests, 225 classes, 0 échec, 0 erreur, 0 ignoré**, fichiers tous datés du 23/12 entre 16 h 30 min 06 s et 16 h 30 min 08 s. Désormais, l'horodatage des fichiers de `build/test-results` est vérifié avant chaque commit, et aucun test ciblé n'est lancé pendant une suite complète.

### Écarts de B4, à reporter dans la conception

1. **Place fixe remplacée ou retirée (consignes du 23/12)** : les octets d'avant 1i ne sont jamais perdus ni bloquants. Concerne les six places fixes à `byte[]`, le justificatif d'absence et la signature du client.
   - **Copie au premier accès** : avant la transaction, si aucun fichier du propriétaire n'a l'empreinte des anciens octets (élément que la 0055 n'a pas repris), ils sont déposés dans GridFS sans contrôle de taille ni de type (Q2) et le sha256 du dépôt est vérifié (`FichierService.preparerReprise`). Dans la transaction du propriétaire, leur métadonnée est écrite (`origine REPRISE_AU_PREMIER_ACCES`, nom et type déclarés du document) : `REMPLACE` au remplacement, `remplacePar` = nouveau fichier ; `RETIRE` au retrait, avec le motif, l'auteur et la date, `remplacePar` = ancien fichier s'il existe (`reprendreEtVider`). Un dépôt dont la transaction échoue est un orphelin (B5).
   - **Règle de vidage** : les anciens octets ne quittent le document que si un fichier de la place (ancien `fichierId`, nouveau, ou copie) a une métadonnée et leur empreinte. Sinon ils restent et le cas est écrit au journal applicatif (WARN : type et id du propriétaire, place, sans nom de fichier).
   - Le remplacement et le retrait aboutissent toujours : pas de 409 (une ChangeUnit ne se rejoue pas d'elle-même, l'utilisateur serait bloqué sans recours). Après un retrait, les octets ne sont plus servis (404).
   - Tests : `remplacer_un_element_non_repris_copie_ses_anciens_octets_une_seule_fois`, `retirer_un_element_non_repris_copie_ses_anciens_octets_et_ne_les_sert_plus` (copie unique, vérifiée octet par octet).
   
   **Pour B6, rattrapage des éléments non repris au premier démarrage V3** (migration interrompue puis reprise, ou élément écrit hors du parcours prévu) : (a) la 0055 est reprenable, elle saute les éléments qui ont déjà `fichierId` et reprend les autres au démarrage suivant ; (b) entre-temps, la route de flux sert les anciens octets (repli), et le premier remplacement ou retrait les copie (ci-dessus) ; (c) `controles-apres-1i.js` compte les **éléments avec octets sans `fichierId`** (attendu 0), résultat que le prestataire renvoie. Un écart non nul se traite en redémarrant l'application (la 0055 inachevée repasse) ; si la 0055 est déjà inscrite comme appliquée, par une nouvelle ChangeUnit de rattrapage, jamais par une écriture manuelle.
2. **Photo d'intervention non conservée** à la modification de la fiche : son fichier passe en `RETIRE` (avant 1i, elle était effacée du document).
3. **Signature du client** : la fiche ne garde que `fichierId` ; l'écran reçoit toujours une data URL, reconstruite depuis GridFS. La même signature renvoyée (même empreinte) ne crée pas de nouveau fichier. Le PDF de l'intervention la lit dans GridFS.
4. **Contrôle qualité chimie** : contrôle, photos et lot sont écrits en une transaction (avant 1i, contrôle puis lot, l'un après l'autre).
5. **Photo d'un employé** : type réel du contenu (toujours `image/jpeg` avant) ; `photoUrl` du DTO corrigée (`/api/gestion-personnel/employes/{id}/photo`, l'ancienne route n'existait pas ; le front ne s'en sert que comme indicateur).
6. **Nom de fichier dans `Content-Disposition`** : un nom ASCII garde `filename="…"` comme avant (guillemets échappés) ; un nom accentué reçoit un repli ASCII plus `filename*` (RFC 5987), Spring laissant passer des guillemets non échappés dans sa forme encodée.
7. **Détection du type** : `DetectionType` pose et relâche lui-même sa marque sur le flux, Tika 4 ne rembobinant plus le flux qu'on lui passe (trouvé par le test octet par octet).
8. Une écriture nouvelle hors des types admis de sa catégorie est refusée en **415 `TYPE_NON_ADMIS`** par la route de son propriétaire (Q2 : les fichiers existants restent, cas `TYPE_NON_ADMIS` non bloquant en 0055).

### Écarts de B5

1. **`ActionAudit.PURGE`** ajouté pour tracer une suppression technique autorisée par D4 (aucune action d'audit existante ne convenait).
2. **Délai de 7 jours en code** (`OrphelinsFichiersJob.DELAI`), pas en paramètre daté : marge technique (une transaction dure quelques secondes), pas une règle métier.
4. **Garde-fou du job** (demandé le 23/12) : au-delà de `fichiers.orphelins.seuil-alerte` candidats en un passage (50 par défaut), le job ne retire rien, écrit une alerte au journal applicatif et au journal d'audit, et attend une intervention. `ActionAudit.ALERTE` est ajouté pour cette trace (`PURGE` serait faux : rien n'est supprimé). Le seuil est une **propriété** de l'application (garde technique, comme le cron), pas un paramètre daté. Au plus seuil + 1 candidats sont gardés en mémoire pendant le repérage.
3. **Dépôts inachevés** (morceaux sans `fs.files`, arrêt brutal pendant l'écriture) retirés eux aussi : `controles-apres-1i.js` comptera les morceaux orphelins (attendu 0 hors dépôts de moins de 7 jours).

### Fichiers de plantage de la JVM dans l'historique (vérification du 24/12)

Recherche `git log --all -- 'hs_err_pid*' 'replay_pid*'` dans les deux dépôts, après `git fetch` :

| Dépôt | Fichier | Ajouté par | Retiré par | Encore présent à la pointe de | Poussé sur `origin` |
|---|---|---|---|---|---|
| backend | `hs_err_pid19080.log` (rapport de plantage, 113 Ko) | `82c9a25` « my commit » (27/10/2025) | fusion `36fd97b` (PR #10, 12/08/2026) | aucune branche | oui (`82c9a25` est dans 17 branches d'`origin`) |
| backend | `replay_pid19080.log` (journal de recompilation, 1,8 Mo) | `82c9a25` | `c9cd1a8` (B5, `refonte/v3-1i-fichiers` seulement) | 20 branches locales et 16 d'`origin`, dont `main`, `refonte/v3` et les sous-branches 1a à 1g | oui |
| front | aucun | — | — | — | — |

**Contenu (lu en entier, puis passé à gitleaks : aucune fuite)** :
- `hs_err_pid19080.log` : plantage d'un démon Gradle 8.13 (ligne de commande de la JVM, options `-Xmx512m`, etc.). Sa section « Environment Variables » ne contient que `JAVA_HOME`, `CLASSPATH`, `PATH`, `USERNAME`, `OS`, `PROCESSOR_IDENTIFIER`, `TMP` et `TEMP` : **aucun mot de passe, aucune clé, aucun jeton, aucune adresse de connexion** (pas de `mongodb://`, `jdbc:`, URL, `JWT_*`, `MAIL_*`, `GOOGLE_*`, `MONGO_*`). Seules adresses : `127.0.0.1` (connexion locale du démon Gradle). Il révèle seulement le nom de la session Windows (`USERNAME` et les chemins `C:\Users\…`), le modèle du processeur et la version de Windows du poste : informations du poste, sans secret.
- `replay_pid19080.log` : liste des classes et méthodes chargées par le compilateur de la JVM (Gradle, javac, Guava, JDK). Les occurrences de « password », « secret », « token » et « google » sont des **noms de classes** (`PasswordCredentials`, `SecretKeySpec`, `Tokens`, `com/google/common/…`) ; aucune valeur. Les seules chaînes sont `File.separator` et `File.pathSeparator`.

**Décision** : aucune réécriture d'historique (aucun secret ; règle permanente). Aucune rotation de secret nécessaire. Les deux motifs sont exclus par le `.gitignore` (lignes 40 et 41) ; `replay_pid19080.log` disparaîtra des autres branches à leur fusion de `refonte/v3`, puis de `main` au basculement.

## 11. Écrans cassés en production (version actuelle)

Pour information seulement, **sans correction sur `main` / `master`** (même règle que `1d2-convergence.md` §6 et `1e-articles.md` §11). Constats tirés du code de `main` et `master`, non rejoués sur le serveur.

| Écran | Défaut | Effet |
|---|---|---|
| RH › Dossier employé › fiche, onglet **Documents** | Le lien « ouvrir » d'un document est `<a [href]="doc.fichierUrl" target="_blank">`, où `fichierUrl` vaut le chemin **relatif** `/api/gestion-personnel/documents/{id}/telecharger` (`DocumentEmployeService`) : ouvert depuis le front, il vise l'adresse du front et non celle de l'API, et un lien ne porte pas le jeton | Le document ne s'ouvre pas : page introuvable du front, ou 401 si le front et l'API partagent l'adresse. À corriger en 1i par `app-pieces-jointes` (lecture par blob avec le jeton, F4) |

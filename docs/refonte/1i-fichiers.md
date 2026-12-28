# Lot 1 / 1i — Fichiers et pièces jointes

Branche `refonte/v3-1i-fichiers` (backend et front), créée le 22/12/2026 depuis `refonte/v3` (back `69a5121`, front `ed83e85`). Plan validé le 22/12 ; décisions D12 et §3.6 phase 1 de `lot-1-conception.md`, ligne F007.

> **Sous-branche terminée** : backend B0 à B9 (24/12, suite 1 390 / 0), écrans F1 à F6 (24/12 et 28/12, Jest 529 / 0), e2e **78 passed trois fois de suite** (28/12). Prête à fusionner dans `refonte/v3`, après votre accord.

### Résumé en 10 lignes

1. Les fichiers passent des `byte[]` des documents Mongo à **GridFS** (même base, seau `fs`), avec une fiche par fichier dans **`fichiers`** (type reconnu par la signature, taille, sha256, propriétaire, emplacement, catégorie, statut `ACTIF` / `REMPLACE` / `RETIRE` / `ARCHIVE`).
2. Le droit sur un fichier se déduit de son **propriétaire** (`ControleAccesFichier`), comme la route de flux d'avant 1i, plus le périmètre, la règle de santé et le périmètre des congés pour le justificatif ; oracle `ControleAccesFichierMigrationIT` : 630 décisions des comptes migrés, **0 écart**.
3. Routes communes `/api/fichiers` (lister, lire, déposer, remplacer, retirer avec un motif) et écran commun « Fichiers à vérifier » (`/api/fichiers/rapprochements`).
4. Les 12 routes de flux existantes restent en **façade**, mêmes octets et mêmes en-têtes (test octet par octet), et écrivent désormais dans GridFS seulement ; les deux `DELETE` de fichier deviennent `POST …/retirer {motif}`.
5. Migration **`0055-fichiers-gridfs`** (phase 1) : 13 emplacements copiés par lots de 100 fichiers ou 50 Mo, un seul contenu en mémoire, empreinte comparée, anciens octets gardés, reprenable après interruption ; un fichier douteux est copié et ouvre un cas non bloquant ; une empreinte divergente ne bloque jamais le démarrage (`ECHEC_COPIE`, attendu 0).
6. Copie **au premier accès** : remplacer ou retirer un élément pas encore copié copie d'abord ses anciens octets ; le cas `ECHEC_COPIE` de la place se ferme alors.
7. Job hebdomadaire des **orphelins** GridFS, avec garde-fou (au-delà de 50 candidats, rien n'est retiré, alerte).
8. Scripts du prestataire **`rapport-a-blanc-1i.js`** (nombre de fichiers, volume, lots, cas prévus, **durée estimée**, espace disque, taille des sauvegardes) et **`controles-apres-1i.js`** (empreintes recalculées sur GridFS et sur les anciens octets, orphelins, égalités avec le rapport à blanc), alignés sur la migration par `RapportABlanc1iScriptIT`.
9. Annexe 1i de `basculement-v3.md` complète : supervision du conteneur allongée au premier démarrage, espace disque, sauvegardes, reprise, résultats à renvoyer, retour arrière.
10. Détection du type : `tika-core` **4.3.0** (décision du 22/12) ; jeu e2e `9107`.

## 0. Décisions prises pendant la sous-branche

| Date | Décision |
|---|---|
| 22/12 | Plan accepté : Q1 `tika-core` ; Q2 types admis par catégorie, fichiers existants hors types conservés (`TYPE_NON_ADMIS`, non bloquant) ; Q3 statut `RETIRE` ; Q4 un écran commun ; Q5 documents RH gardés, onglet Documents en lecture par `app-pieces-jointes` plus « Autres pièces » ; Q6 pièces jointes des sanctions branchées ; Q7 signature du client reprise (13 emplacements) ; Q8 `CONSULTATION_FICHIER` pour le justificatif, les documents RH, le contrat RH et les pièces des sanctions. Écarts admis : périmètre appliqué aux fichiers, sanctions réservées à la RH et à la Direction |
| 22/12 | 0055 : lots bornés en volume (50 Mo) et en nombre (100), un fichier à la fois en mémoire ; rapport à blanc avec nombre, volume et estimation de durée ; annexe : surveillance du conteneur allongée, espace disque, sauvegardes ; reprise testée |
| 23/12 | Place fixe remplacée ou retirée : copie au premier accès, jamais de 409 ; garde-fou du job des orphelins |
| 24/12 | Empreinte divergente : la migration continue (`ECHEC_COPIE`) ; justificatif : périmètre des congés dès B6 ; pas de nouvel essai automatique (rattrapage par ChangeUnit) ; le cas `ECHEC_COPIE` se ferme à la copie au premier accès ; un changement limité aux commentaires ou à la documentation se commite après compilation et tests ciblés |

## 1. Backend : ce qui a été fait (B0 à B9)

| Étape | Commit | Contenu |
|---|---|---|
| B0 | front `93125d7` | Branches ; `.gitignore` du front : `e2e-echec-passage-*/` |
| B1 à B3 | `5586cfe` (1 363 / 0) | `StockageFichiers` sur GridFS, `fichiers`, `CategorieFichier` et types admis, paramètre `fichiers.tailleMaxMo` (10 Mo, module « fichiers » lisible par tout compte connecté), `ControleAccesFichier`, `FichierService`, `/api/fichiers`, `CONSULTATION_FICHIER` au journal des accès, index `0116` (fichiers, `fs.files`, `fs.chunks`, avancé de B6 : sans lui, le premier dépôt crée seul les index de GridFS et `IndexesAttendusIT` les voit non déclarés) |
| B4 | `eded2f9` (commité sur une suite à 1 370 / 0, antérieure au point 12 ; vérifié ensuite par la suite à 1 373 / 0 de B5, voir ci-dessous) | Façades : les 12 emplacements qui ont une route écrivent dans GridFS seulement et lisent `fichierId` d'abord, les octets d'avant 1i ensuite (`FichierService.place`) ; réponse commune `ReponseFichier` (flux, `Content-Length`, nom échappé) ; `DELETE …/contrats/{id}/fichier` et `DELETE …/matieres-premieres/{id}/fiche-securite` remplacés par `POST …/retirer {motif}` (même droit) ; operationId et réponses binaires déclarés ; `TerrainExceptionHandler` traduit `FichierException`. Test `FacadesFichiersOctetParOctetIT` (11 routes, mêmes octets et en-têtes avant et après reprise, écriture nouvelle, remplacement, retrait, type refusé, signature, remplacement et retrait d'un élément non repris : copie unique au premier accès) |
| B5 | `c9cd1a8` (1 374 / 0) | `OrphelinsFichiersJob` (dimanche 03 h 30, Dakar ; `fichiers.orphelins.cron`) : retire les dépôts `fs.files` de plus de 7 jours qu'aucune métadonnée `fichiers` ne désigne (avec leurs morceaux), et les morceaux `fs.chunks` d'un dépôt inachevé de plus de 7 jours (date de l'identifiant) ; un fichier décrit n'est jamais retiré, quel que soit son statut ; chaque retrait au journal d'audit (`PURGE`, identifiant et taille). **Garde-fou** : les candidats sont d'abord repérés sans rien retirer ; au-delà de `fichiers.orphelins.seuil-alerte` (50 par défaut, dépôts et dépôts inachevés comptés ensemble), rien n'est retiré, une alerte part au journal applicatif (ERROR) et au journal d'audit (`ALERTE`, comptages seulement), et chaque passage la renouvelle jusqu'à l'intervention. Liste blanche D4 : classe ajoutée aux suppressions permanentes de `SuppressionsInterditesArchTest`, qui surveille désormais aussi `GridFsOperations`. Test `OrphelinsFichiersJobIT` (2 tests : retraits et traces ; garde-fou à 51 candidats, alerte renouvelée, retrait après seuil relevé). Avertissement MapStruct `fichierContratFichierId` traité (`ContratMapper` : cible ignorée, l'identifiant n'est posé que par le serveur) |
| B6 | `3ab1dba` (suite 1 386 / 0, 227 classes, 24/12 10:26 ; commentaires corrigés après la suite, compilation et tests ciblés verts) | Migration `0055-fichiers-gridfs` (`FichiersGridFsMigration`, ChangeUnit **non transactionnelle**) : les 13 emplacements (`EMPLACEMENTS` : photo de la fiche, contrat, document RH, justificatif, pièces des sanctions, photo et fiche technique de l'article, FDS, photos des contrôles Chimie et Terrain, photos et signature de l'intervention, cahier des charges) recensés **sans les octets** (agrégation : taille, nom, type, date), puis copiés par **lots bornés à 100 éléments et 50 Mo cumulés** ; un seul contenu lu à la fois (projection), déposé en flux, empreinte comparée, métadonnées et `fichierId` en une transaction par lot ; octets laissés en place. **Empreinte divergente** : dépôt retiré et réessayé une fois, puis élément laissé sans `fichierId` (octets servis comme avant), cas `ECHEC_COPIE`, comptage `echecsCopie` au rapport, et la migration **continue** ; le cas se ferme quand une copie ultérieure réussit (ChangeUnit de rattrapage ou copie au premier accès : point 10 ci-dessous). **Justificatif** : le registre `ControleAccesFichier` reprend le périmètre des congés de la route d'avant 1i. Cas `FICHIER_A_VERIFIER` (4 motifs), décisions `CONSERVER` / `RETIRER` du fichier `0055-fichiers-gridfs.csv` ou de l'écran commun `/api/fichiers/rapprochements` (`RapprochementFichiersController` : liste filtrée par le droit de lecture du propriétaire, décision en VALIDATION sur son module, vérifiée par le service). Tests `FichiersGridFsMigrationIT` (6 : 13 emplacements, 0 divergence, rejeu sans écriture ; 4 motifs et décisions ; 6 fichiers de 9,5 Mo en lots de 5 puis 1, un seul contenu en mémoire ; interruption au 150ᵉ dépôt puis reprise sans doublon ; empreinte divergente reprise au second essai ; octets gardés copiés en `REMPLACE`), `RapprochementFichiersIT` (4, sécurité active) ; `FacadesFichiersOctetParOctetIT` passe par la vraie migration (10, dont un dépôt corrompu au 3ᵉ élément : la migration se termine, les autres sont copiés, l'élément reste servi, puis copié au second appel du bean, comme le ferait une ChangeUnit de rattrapage) ; `FichiersSecuriteIT` (7, dont `rh.absences` seul hors du périmètre des congés : refusé) ; `MigrationsIT` inscrit la 0055 |
| B7 | `029c710` (suite 1 389 / 0, 228 classes, 24/12 12:36 à 12:55) | Oracle **`ControleAccesFichierMigrationIT`** : sur le jeu des 15 comptes migrés de `MigrationDroitsIT` (Directrice exclue), la décision réelle du registre `ControleAccesFichier` (`exiger`, propriétaire en base) est comparée, pour 45 triplets type / catégorie / action, à la décision effective d'avant 1i de la route équivalente (`decisions-avant.json`, plus le périmètre des congés pour le justificatif) : 14 comptes, 630 décisions, 129 accordées, **0 écart** ; chaque triplet est accordé à un compte au moins et refusé à un autre (oracle non dégénéré) ; rapport `build/rapports-1i/controle-acces-fichiers.txt`. Retraits : niveau SAISIE déclaré explicitement (`POST /api/fichiers/{id}/retirer` : `verifieParLeService('SAISIE')`, le registre tranche ; contrat et fiche de sécurité : `peut(cle, 'SAISIE')`, même décision que la déduction POST), vérifié par le nouveau test `les_routes_de_retrait_declarent_leur_niveau` de `NiveauxExplicitesArchTest` ; `décider` y était déjà couvert. Cas `ECHEC_COPIE` fermé par la copie au premier accès (`FichierService.reprendreEtVider`, `COPIE_REUSSIE`, journal d'audit), test dans `FacadesFichiersOctetParOctetIT` |
| B8 et B9 | `95a9134` (suite 1 390 / 0, 229 classes, 24/12 15:29 à 15:51) | **B8** : `ops/mongo/rapport-a-blanc-1i.js` (lecture seule ; simule la 0055 : par emplacement, éléments lus, vides, illisibles, copiés et volume en Ko, lots bornés comme la migration, motifs ; cas prévus par motif ; vitesse de lecture mesurée et **durée estimée**, fourchette haute ; espace supplémentaire et espace libre ; taille des sauvegardes avant et après) et `ops/mongo/controles-apres-1i.js` (huit « attendu 0 » : élément avec octets sans `fichierId`, `fichierId` vers une fiche absente, empreinte divergente sur les anciens octets et sur GridFS recalculée par `require('crypto')` morceau par morceau, fiche sans propriétaire ou sans contenu, morceau orphelin, cas `ECHEC_COPIE` ouvert ; 33 égalités avec le rapport à blanc ; `collStats`). Test `RapportABlanc1iScriptIT` (jeu des 13 emplacements, 23 fichiers dont six de 9 Mo, chaque motif ; le rapport de la 0055 égale le rapport à blanc clé par clé ; altérations vues par les contrôles). **B9** : jeu e2e `9107` (`E2eFichiersSeed`, ChangeUnit non transactionnelle : fichiers d'avant 1i posés sur deux articles, deux documents RH et une sanction d'`E2E-A02`, puis 0055 rejouée ; cas `TYPE_NON_ADMIS` côté Stock et `TYPE_DIVERGENT` côté RH ; une pièce libre `AUTRE` déposée après 1i), vérifié par `E2eSeedIT` ; annexe 1i de `basculement-v3.md` complétée ; `CLAUDE.md` ; écarts reportés dans `lot-1-conception.md` ; contrat OpenAPI réexporté par la suite (`ContratOpenApiExportIT`) |

## 2. Migrations : rapports sur les jeux de test

Tous les jeux sont construits dans les tests (Testcontainers `mongo:7.0` en replica set), sans accès au serveur.

| Jeu | Résultat |
|---|---|
| `FichiersGridFsMigrationIT`, 13 emplacements | tous copiés, **0 divergence d'empreinte**, octets laissés en place ; rejeu : aucune écriture (base déjà migrée) |
| idem, 6 fichiers de 9,5 Mo | lots de 5 puis 1 (borne de 50 Mo), un seul contenu en mémoire à tout instant |
| idem, interruption au 150ᵉ dépôt | reprise sans doublon ; les dépôts du lot interrompu restent orphelins (job B5) |
| idem, empreinte divergente | dépôt retiré et réessayé ; second échec : élément non copié, servi par sa façade, cas `ECHEC_COPIE`, migration terminée |
| `RapportABlanc1iScriptIT` (23 fichiers, 65 Mo) | rapport à blanc = rapport de la 0055 clé par clé : 23 copiés, 14 lots, 5 fichiers à vérifier (`TYPE_NON_ADMIS` 2, `TYPE_INCONNU` 1, `TYPE_DIVERGENT` 1, `TROP_VOLUMINEUX` 1), 1 signature illisible, 2 éléments vides ; lecture mesurée 48 Mo/s, durée estimée 8 s (fourchette haute 16 s) ; contrôles d'après : 8 « attendu 0 » à 0, 33 égalités ; un morceau GridFS altéré et un `fichierId` retiré sont vus |
| `ControleAccesFichierMigrationIT` (14 comptes migrés) | 45 triplets type / catégorie / action, 630 décisions, 129 accordées, **0 écart** avec les routes d'avant 1i ; rapport `build/rapports-1i/controle-acces-fichiers.txt` |
| `MigrationDroitsIT` | `ROUTES_REMPLACEES` : les deux `DELETE` devenus `…/retirer`, même décision compte par compte ; aucun écart nouveau |

Sorties des scripts sur le jeu : `build/rapports-1i/rapport-a-blanc-1i.txt` et `controles-apres-1i.txt` (comptages seulement, aucun nom de fichier ni identifiant).

## 3. Tests

Suite complète obtenue le 24/12 (15:29 à 15:51) : **1 390 tests, 229 classes, 0 échec, 0 erreur, 0 ignoré** (1 353 en fin de 1f, plus 37).

| Classe | Tests | Objet |
|---|---|---|
| `StockageFichiersIT` | 4 | dépôt, lecture, sha256, taille maximale |
| `FichiersSecuriteIT` | 7 | sécurité active : 401, 403 par propriétaire, SANTE, périmètre, `rh.absences` seul hors du périmètre des congés |
| `FacadesFichiersOctetParOctetIT` | 11 | routes de flux identiques octet par octet avant et après reprise ; écriture, remplacement, retrait, type refusé ; copie au premier accès ; cas `ECHEC_COPIE` fermé |
| `OrphelinsFichiersJobIT` | 2 | retraits tracés ; garde-fou à 51 candidats |
| `FichiersGridFsMigrationIT` | 6 | voir §2 |
| `RapprochementFichiersIT` | 4 | écran commun : liste filtrée, décision en VALIDATION, 400 sur un `ECHEC_COPIE` |
| `ControleAccesFichierMigrationIT` | 1 | oracle des comptes migrés |
| `RapportABlanc1iScriptIT` | 1 | scripts du prestataire |
| `NiveauxExplicitesArchTest` | +1 | les routes de retrait déclarent leur niveau |
| modifiés | — | `MigrationsIT` (0055 ponctuelle), `IndexesAttendusIT` (0116, GridFS), `RoutesSuppressionIT` (les deux `DELETE` retirés de la liste en sursis), `SuppressionsInterditesArchTest` (`GridFsOperations` surveillé, job en liste blanche), `E2eSeedIT` (9107), slices des contrôleurs RH, tests des services RH et chimie |

## 4. Contrats d'API modifiés (à annoncer au front)

Contrat réexporté par `ContratOpenApiExportIT` pendant la suite (`openapi/pointic-api.json` du front, commité en F1).

| Route | Changement |
|---|---|
| `GET /api/fichiers?proprietaireType=&proprietaireId=&historique=` | nouvelle (`listerFichiers`) : `FichierDto[]` (id, nom, type, taille, catégorie, statut, auteur résolu, date) |
| `GET /api/fichiers/{id}?telecharger=` | nouvelle (`lireFichier`) : flux binaire, `Content-Disposition` (`inline`, ou `attachment` avec `telecharger=true`) ; 404 si retiré |
| `POST /api/fichiers` (multipart `fichier`, `proprietaireType`, `proprietaireId`, `categorie`) | nouvelle (`deposerFichier`) : pièce libre ; 413 `TROP_VOLUMINEUX` au-delà de `fichiers.tailleMaxMo`, 415 `TYPE_NON_ADMIS`, 400 `CATEGORIE_NON_ADMISE` |
| `POST /api/fichiers/{id}/remplacer` (multipart) | nouvelle (`remplacerFichier`) ; 409 `FICHIER_INACTIF` si le fichier n'est plus actif |
| `POST /api/fichiers/{id}/retirer {motif ≥ 10}` | nouvelle (`retirerFichier`), SAISIE vérifiée par le registre |
| `GET /api/fichiers/rapprochements`, `GET …/{id}`, `POST …/{id}/decider {action, motif}` | nouvelles (`listerFichiersAVerifier`, `lireFichierAVerifier`, `deciderFichierAVerifier`) : écran commun « Fichiers à vérifier », `CONSERVER` / `RETIRER` |
| `DELETE /api/gestion-personnel/contrats/{id}/fichier` | **supprimée**, remplacée par `POST …/contrats/{id}/fichier/retirer {motif}` |
| `DELETE /api/production-chimie/stock-chimie/matieres-premieres/{id}/fiche-securite` | **supprimée**, remplacée par `POST …/{id}/fiche-securite/retirer {motif}` |
| 12 routes de flux (photo et documents de l'employé, contrat, justificatif, photo et fiche technique de l'article, FDS, photos des contrôles et des interventions, cahier des charges) | chemin et droit inchangés ; `operationId` explicites, réponse binaire déclarée ; vrai type du contenu (photo de l'employé : plus toujours `image/jpeg`) ; nom échappé ; **415 `TYPE_NON_ADMIS`** pour une écriture hors des types admis ; un fichier retiré répond 404 |
| `DossierEmployeDto.photoUrl` | corrigée (`/api/gestion-personnel/employes/{id}/photo`) |
| paramètre `fichiers.tailleMaxMo` | nouveau (10 Mo, lisible par tout compte connecté), à lire par le front au lieu de ses constantes de 1c |

## 5. Écarts avec le plan (reportés dans `lot-1-conception.md`, section 1i)

### Écarts de B4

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

### Écarts de B6

1. **ChangeUnit non transactionnelle** (`transactional = false`) : le contenu se dépose hors transaction (D12) et une transaction Mongock unique ne tiendrait pas le volume. Une transaction par lot (métadonnées, `fichierId`, cas). Interrompue, la migration n'est pas inscrite au registre et repart au démarrage suivant : les éléments déjà repris sont sautés, les dépôts du lot interrompu restent orphelins (job B5).
2. **Mémoire** : un seul contenu tenu à la fois, vérifié par un compteur de la migration (`Observateur`, test avec 6 fichiers de 9,5 Mo), pas par une mesure du tas (trop variable). Le recensement garde en mémoire une ligne légère par élément (identifiant, taille, nom, type, date : quelques centaines d'octets), jamais les octets.
3. **Élément déjà repris** (il a un `fichierId`) : sauté sans relire ses octets si leur taille est celle du fichier en place. Taille différente (octets gardés par la règle de vidage de B4) : relus, et copiés en `REMPLACE` (`remplacePar` = fichier en place) si aucun fichier du propriétaire n'a leur empreinte. Une signature (texte) est toujours relue. Reste non détecté : même taille, contenu différent ; `controles-apres-1i.js` (B8) recalcule les empreintes.
4. **Un motif principal par cas**, dans l'ordre `TYPE_INCONNU`, `TYPE_NON_ADMIS`, `TYPE_DIVERGENT`, `TROP_VOLUMINEUX` ; tous les motifs sont comptés au rapport (`motifTypeDivergent`…). `RETIRER` est refusé seulement si le motif principal est `TROP_VOLUMINEUX` (fichier lisible, à remplacer depuis sa fiche). Équivalences de type (`image/jpg`, `image/x-png`…) : pas de divergence.
5. **Fichier de décisions** : `idSource` = id du fichier, ou `TYPE_PROPRIETAIRE:idProprietaire:emplacement` (`INTERVENTION:65a…:photos.0`) ; actions `CONSERVER`, `RETIRER` ; fichier absent = aucune décision (aucun n'est livré, comme pour les autres migrations). `RETIRER` passe le fichier en `RETIRE` (plus servi, sa route répond 404), les octets restent jusqu'à la phase 2.
6. **Écran** : la décision de l'écran est appliquée par la partie « décisions » de la migration (`rejouer()`), sans relancer la copie ; journal d'audit sur le cas et sur le fichier retiré. La liste vérifie le droit cas par cas (une lecture du propriétaire par cas ; les cas devraient être rares) et s'arrête à 200.
7. **Emplacements alignés** : les photos d'intervention s'écrivent désormais `photos.<rang>` (B4 écrivait `photos`), comme les contrôles et la migration. Lecture des data URL mise en commun (`services/fichiers/DataUrl`).
8. **Date d'un fichier repris** : celle du document quand elle existe (`dateUpload`, `createdAt`), sinon la date de l'identifiant du propriétaire.
9. **Justificatif d'absence (correction du 24/12)** : la route d'avant 1i (`GET /api/temps-presences/absences/{id}/justificatif`) applique le périmètre des congés (`CongeIdentiteService.perimetreLecture` : RH des congés, c'est-à-dire VALIDATION sur `rh.conges`, ou Direction pour toutes les absences ; sinon soi-même et ses subordonnés). Le registre `ControleAccesFichier` reprend cette règle pour toute action sur un justificatif, avant la règle SANTE : aucun compte ne gagne l'accès à une donnée de santé (un compte avec `rh.absences` seul, hors de ce périmètre, est refusé : test de `FichiersSecuriteIT`). `ControleAccesFichierMigrationIT` (B7) le confirmera compte par compte.
10. **Empreinte divergente (correction du 24/12)** : la migration ne s'arrête jamais pour un fichier (elle tourne au démarrage). Dépôt retiré (`PURGE`, objet `depotFichierDivergent`, identifiant seulement) et réessayé une fois ; au second échec, l'élément reste sans `fichierId` (la façade sert ses octets), cas `FICHIER_A_VERIFIER` motif `ECHEC_COPIE` (clé `TYPE:idProprietaire:emplacement`, sans fichier : visible à l'écran par ceux qui lisent le propriétaire, sans action), comptages `echecsCopie` et `echecs<Emplacement>` au rapport (attendu 0). **Pas de nouvel essai automatique** (précision du 24/12) : la migration se termine normalement malgré l'échec, Mongock l'inscrit, et elle ne repasse plus. Trois choses restent vraies : l'élément est servi par sa façade (repli sur les octets) ; s'il est remplacé ou retiré à l'écran, ses anciens octets sont copiés par `FichierService.preparerReprise` (B4, copie au premier accès en **écriture** ; une simple lecture ne copie rien) ; sinon, l'équipe livre une **ChangeUnit de rattrapage** (nouvel ordre) qui rappelle `FichiersGridFsMigration.executer()` : les éléments sans `fichierId` sont retentés et, la copie réussie, leur cas se ferme (`COPIE_REUSSIE`). Le test de `FacadesFichiersOctetParOctetIT` appelle le bean une seconde fois, comme cette ChangeUnit : il ne simule pas un redémarrage Mongock (la 0055 terminée ne repasse pas : `MigrationsIT`, liste des migrations ponctuelles). Un cas `ECHEC_COPIE` dont la place est remplacée ou retirée à l'écran avant le rattrapage se ferme à ce moment (B7, consigne du 24/12) : voir « Écarts de B7 ». L'interruption (arrêt du conteneur pendant la 0055) est un autre cas : la migration n'est alors pas inscrite et Mongock la rejoue entière au démarrage suivant.

### Écarts de B7

1. **Fermeture d'un cas `ECHEC_COPIE`** (consigne du 24/12) : dans la transaction du propriétaire, quand les anciens octets d'une place sont désormais tenus par un fichier (`reprendreEtVider` renvoie vrai), le cas `ECHEC_COPIE` de cette place se ferme (`COPIE_REUSSIE`, `cibleId` = la copie, ou le fichier en place si le nouveau contenu est identique aux anciens octets), avec une ligne `MODIFICATION` « Rapprochement » au journal d'audit. C'est un peu plus large que « quand `preparerReprise` copie » : un remplacement par un contenu identique garde aussi les octets, et le cas n'a plus lieu d'être. Seules les places à fichier unique passent par cette méthode (photo, contrat, justificatif, photo et fiche technique de l'article, FDS, signature, cahier des charges) ; les pièces en tableau (sanctions, photos des contrôles et des interventions) ne se remplacent pas une à une et relèvent du rattrapage.
2. **Oracle des fichiers** : la table des équivalences (type, catégorie, action → route d'avant) est celle du plan (§5) ; une pièce libre (`AUTRE`) n'avait pas de route d'avant : elle est comparée à la lecture complète de son propriétaire (`GET /employes/{id}` avec la vue complète, `GET /produits/{id}`) et à son écriture (`PUT`). Les propriétaires sont construits pour le test, rattachés à un employé et un site sans lien avec les comptes du jeu. Les deux écarts admis le 22/12 (périmètre, sanctions) ne se manifestent pas sur ce jeu (comptes migrés sur tous les sites, droits des sanctions inchangés) : `ECARTS_ADMIS` est vide. La décision sur un fichier à vérifier (`décider`) est nouvelle, sans route d'avant ; elle est couverte par `RapprochementFichiersIT`.
3. **`MigrationDroitsIT`** : les deux `DELETE` remplacés par `…/retirer` y sont depuis B4 (`ROUTES_REMPLACEES`) ; aucun écart nouveau.

### Écarts de B8 et B9

1. **Type reconnu par le rapport à blanc** : par les premiers octets (PDF, JPEG, PNG, WEBP, GIF, ZIP), pas par Tika (mongosh n'a pas Tika). Les nombres de fichiers, de lots et le volume sont exacts ; `motifTypeInconnu` et `motifTypeNonAdmis` peuvent se répartir autrement en production (somme inchangée). Écrit en tête du script et dans l'annexe.
2. **Estimation de durée** : ordre de grandeur, 4 fois la lecture mesurée par le script (sans descendre sous 10 Mo/s), plus 20 ms par fichier et 50 ms par lot ; fourchette haute = le double. Elle sert à régler la supervision du conteneur, pas de critère d'acceptation.
3. **Contrôles d'après** : un fichier remplacé à l'écran après la migration sort des égalités ; les contrôles se jouent donc avant la reprise de l'activité. `depotsSansMetadonnee` est une ligne `[info]` (non nulle après un démarrage interrompu, retirée par le job après 7 jours).
4. **Annexe 1i** : les commandes déjà écrites en B6 visaient un service `app` qui n'existe pas ; corrigées (`springboot`, conteneur `springboot-backend`), comme à l'étape 9.
5. **Jeu e2e `9107`** : les fichiers d'avant 1i sont posés en octets puis la 0055 est rejouée (cas ouverts par la migration elle-même, comme au basculement) ; ChangeUnit non transactionnelle comme la 0055. Aucun nouveau compte : `rh@`, `stock@`, `limite@` et la Directrice suffisent aux parcours prévus (F6).

### Relecture des commandes de `basculement-v3.md` (24/12, annexes 1a à 1i)

Toutes les commandes du document ont été relues contre `docker-compose.yml` et le `Dockerfile` de la V3, et contre l'ancienne pile (`docker-compose.yml` de `main` : `mongo:6`, conteneur `mongo`, sans authentification, base `pointage_cleanic`). Les scripts ont été joués sous les deux formes dans des conteneurs jetables `mongo:6` et `mongo:7.0` (retirés ensuite).

| # | Écart | Où | Correction |
|---|---|---|---|
| 1 | **Scripts joués par redirection** (`mongosh … < ops/mongo/x.js`). En entrée standard, `mongosh` passe en mode interactif : invites et valeurs intermédiaires dans la sortie pour les 12 scripts, et **clés fausses** pour `rapport-a-blanc-1e`, `-1f`, `-1i` et `controles-apres-1i` (« Invalid REPL keyword », par exemple `lusDOSSIER,PHOTO` au lieu de `lusDossierPhoto`). Les tests jouent `--file` : la forme documentée n'était pas celle qui avait été vérifiée | étape 2, annexes 1d, 1d-2, 1e, 1f, 1i (avant et après) | `docker cp … mongo:/tmp/`, puis `mongosh … --file /tmp/x.js` ; règle générale écrite en tête du document. Les 12 scripts passent sous cette forme sur `mongo:6` et `mongo:7.0` (code de sortie 0, aucune erreur). Si un de ces scripts a déjà été joué en production sous l'ancienne forme, sa sortie est à refaire |
| 2 | **Scripts absents avant l'étape 6** : les étapes « avant » (étape 2, rapports à blanc) appelaient `ops/mongo/…` dans le dossier de déploiement, qui garde l'ancienne version jusqu'au `git pull` de l'étape 6 (l'étape 5 arrête la pile avec l'ancien `docker-compose.yml`) : ces scripts n'y existent pas encore | prérequis, étape 2, annexes 1d à 1i | la V3 est posée à part dans `~/v3` (prérequis) ; les commandes « avant » copient depuis `~/v3/ops/mongo/`, celles d'après depuis `ops/mongo/` |
| 3 | `docker compose stop app` : aucun service `app` | retours arrière 1g et 1d | `docker compose stop springboot` (même défaut que celui corrigé en B9 dans l'annexe 1i) |
| 4 | Relèvement du seuil des orphelins « puis redémarrage » : `docker compose restart` ne relit pas `.env` (`env_file` n'est lu qu'à la création du conteneur) | annexe 1i | `docker compose up -d springboot`, qui recrée le conteneur |
| 5 | **Mise en forme introduite par la correction 1** (relevé le 28/12) : dans les blocs de commandes placés sous une puce (indentés de deux espaces), la ligne `docker exec …` ajoutée après `docker cp …` commençait en colonne 0, ce qui ferme la puce et le bloc : la commande s'affichait hors du bloc, en texte courant | annexes 1d, 1d-2, 1e, 1f, 1i (11 lignes) | lignes réindentées de deux espaces ; commandes inchangées |

Vérifié sans écart : noms des services (`mongo`, `mongo-init`, `springboot`) et des conteneurs (`mongo`, `mongo-init`, `springboot-backend`), base `pointage_cleanic` avant et après, variables `MONGO_INITDB_ROOT_*` présentes dans le conteneur `mongo`, `mongodump` / `mongorestore` / `mongosh` présents dans `mongo:6` et `mongo:7.0`, messages de `mongo-init` (`ops/mongo/initialiser-replica-set.js`), `Started PointageCleanicApplication`, aucun port publié par `mongo`, absence de `healthcheck` sur `springboot` (annexe 1i), variable `FICHIERS_ORPHELINS_SEUILALERTE` (propriété `fichiers.orphelins.seuil-alerte`), restauration par `--archive` en entrée standard (forme correcte pour `mongorestore`).

## 6. Exploitation

Annexe 1i de `docs/exploitation/basculement-v3.md`, pour le prestataire : rapport à blanc la veille (nombre de fichiers, volume, durée estimée, espace disque, sauvegardes : **à renvoyer avant le basculement**), supervision du conteneur allongée au-delà de la fourchette haute plus 10 minutes pendant le seul premier démarrage, espace disque (volume des fichiers présent deux fois jusqu'à la phase 2), taille des sauvegardes, suivi de la migration dans le journal, `echecsCopie` (attendu 0) et migration de rattrapage, reprise après interruption, contrôles d'après, alerte du job des orphelins, retour arrière par la sauvegarde.

## 7. Ce qui reste et questions

- **Phase 2** (vérification puis `$unset` des `byte[]`) : livraison à part, après une observation en production (2 semaines proposées, durée à confirmer par la Direction).
- **Fusion dans `refonte/v3`** (back et front) : après votre accord.
- `conserverJusqua` reste vide (1l).

## 8. Commits et suite complète

| Commit | Étape | Suite |
|---|---|---|
| front `93125d7` | B0 | — |
| `5586cfe` | B1 à B3 | 1 363 / 0 |
| `eded2f9` | B4 | voir ci-dessous |
| `c9cd1a8` | B5 | 1 374 / 0 |
| `70820fd` | documentation (fichiers de plantage) | — |
| `3ab1dba` | B6 | 1 386 / 0 |
| `029c710` | B7 | 1 389 / 0, 228 classes |
| `95a9134` | B8 et B9 | 1 390 / 0, 229 classes, 24/12 15:29 à 15:51 |
| `c4b2887` | documentation : relecture des commandes de `basculement-v3.md` | — (documentation seule : compilation) |
| front `0079e75` | F1 et F2 | Jest 523 / 0 (78 suites) |
| front `29ca642` | F3 à F5 | Jest 529 / 0 (79 suites) |
| front `f8eca6b` | F6 | e2e 78 passed × 3 (28/12) |
| (ce commit) | documentation : compte rendu final, indentation des commandes des annexes (écart 5) | — (documentation seule) |

### Vérification de B4 (correction du 23/12)

B4 a été commité sur des résultats lus dans `build/test-results` qui étaient **ceux d'une suite antérieure au point 12** (1 370 / 0) : le lancement suivant, celui attendu à 1 372, s'était arrêté sur un manque de mémoire native de la JVM des tests (poste de 8 Go, tests ciblés lancés en même temps) et n'avait pas réécrit les résultats. Le commit `eded2f9` a ensuite été vérifié par la suite complète `--rerun-tasks` du 23/12 (B4 commité + B5) : **1 373 tests, 225 classes, 0 échec, 0 erreur, 0 ignoré**, fichiers tous datés du 23/12 entre 16 h 30 min 06 s et 16 h 30 min 08 s. Désormais, l'horodatage des fichiers de `build/test-results` est vérifié avant chaque commit, et aucun test ciblé n'est lancé pendant une suite complète.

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

## 9. Phase F : écrans (front)

| Étape | Commit front | Contenu | Vérification |
|---|---|---|---|
| F1 et F2 | `0079e75` (24/12) | contrat OpenAPI réexporté par la suite 1 390 / 0, tag `fichiers` du client généré ; retrait motivé du fichier du contrat RH (plus de DELETE), appel mort à l'ancien DELETE de la FDS retiré ; libellé `CONSULTATION_FICHIER` ; module de paramètres « fichiers ». Composant commun `app-pieces-jointes` (liste, historique, aperçu image ou PDF lu en blob avec le jeton, téléchargement, dépôt, remplacement, retrait motivé des pièces libres) et `fichiers.util.ts` (types admis, `fichiers.tailleMaxMo`, messages 413 / 415) | `ng build`, Jest 523 / 0, `lint:modifies`, `api:generate` sans différence |
| F3 à F5 | `29ca642` (24/12) | fiche article (`AUTRE`) ; taille maximale lue dans le paramètre daté (constantes de 1c retirées) ; fiche employé : documents RH lus avec le jeton (corrige le défaut du §10) et « Autres pièces » ; fiche sanction (`PIECE_SANCTION`) ; FDS et justificatif lus avec le jeton, « Retirer » la FDS ; écran commun Paramètres › Fichiers à vérifier | `ng build`, Jest 529 / 0 (79 suites), `lint:modifies`, `verif:seuils`, `api:generate` sans différence |
| F6 | `f8eca6b` (28/12) | 5 fichiers, 8 parcours : `pieces-jointes-article`, `pieces-jointes-employe`, `fichier-type-refuse`, `fichiers-droits`, `fichiers-a-verifier` (jeu `9107`) | voir ci-dessous |

**Premier passage du 28/12 : 4 échecs, 74 passed.** Les 4 nouveaux parcours de dépôt attendaient `r.url().endsWith('/api/fichiers')` ; la trace montre que le dépôt part bien au choix du fichier, mais le client généré envoie le propriétaire et la catégorie en paramètres (`POST /api/fichiers?proprietaireType=…&proprietaireId=…&categorie=AUTRE`, 415 attendu reçu) : l'attente ne le reconnaissait jamais. Défaut du parcours, pas du composant. Correctif : `estDepot()` (`e2e/parcours/fichiers.ts`) compare le chemin seul. Second écart, vu ensuite : `fichier-type-refuse` cherchait le refus dans le bloc d'erreur, qui est celui de la lecture de la liste ; le composant affiche le refus d'un dépôt en toast (spec Jest « 415 TYPE_NON_ADMIS ») : le parcours vérifie le toast avec le message du serveur. Vérification des 5 fichiers seuls, base neuve : **8 passed**.

**Passages complets (`npm run e2e`, 78 parcours, 37 fichiers, front `29ca642` + F6), lancés par l'utilisateur le 28/12 :**

| Passage | Résumé |
|---|---|
| 1 | **78 passed** |
| 2 | **78 passed** |
| 3 | **78 passed** |

Aucun échec, aucun parcours ignoré ni instable.

## 10. Écrans cassés en production (version actuelle)

Pour information seulement, **sans correction sur `main` / `master`** (même règle que `1d2-convergence.md` §6 et `1e-articles.md` §11). Constats tirés du code de `main` et `master`, non rejoués sur le serveur.

| Écran | Défaut | Effet |
|---|---|---|
| RH › Dossier employé › fiche, onglet **Documents** | Le lien « ouvrir » d'un document est `<a [href]="doc.fichierUrl" target="_blank">`, où `fichierUrl` vaut le chemin **relatif** `/api/gestion-personnel/documents/{id}/telecharger` (`DocumentEmployeService`) : ouvert depuis le front, il vise l'adresse du front et non celle de l'API, et un lien ne porte pas le jeton | Le document ne s'ouvre pas : page introuvable du front, ou 401 si le front et l'API partagent l'adresse. À corriger en 1i par `app-pieces-jointes` (lecture par blob avec le jeton, F4) |

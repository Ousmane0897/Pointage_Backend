# Lot 1 — Sous-branche 1f : référentiels client et fournisseur, contrat client, grille des salaires datée

Branche `refonte/v3-1f-tiers` (backend depuis `2f5f670`, front depuis `9a8845b`). Plan validé le 17/12/2026. Ce compte rendu couvre le **backend (B1 à B10)** et les **écrans (F1 à F6, §9)**.

### Résumé en 10 lignes

1. Clients et fournisseurs deviennent des fiches uniques (`clients`, `fournisseurs`), avec un code attribué par le serveur (`CLI-0001`, `FRS-0001`) et un NINEA unique.
2. Sites, bons, chantiers, articles et réceptions chimie désignent le tiers **par son identifiant**. Le texte d'une requête n'est plus lu nulle part : il reste comme instantané écrit par le serveur.
3. Le contrat client est une pièce `CTR` : brouillon, numéro à la validation, terminer, annuler, abandonner. Son montant est sous `CA_SITES`.
4. La grille des salaires passe en versions datées. Le bulletin d'un mois passé prend le salaire de base de ce mois (critère 4).
5. RIB et banque passent sur l'employé (`modePaiement`). Les numéros IPRES et CSS de l'employeur sont lus dans les paramètres `entreprise.*`.
6. Reprise (`0049`, `0050`) : une fiche par raison sociale normalisée. Les graphies proches ouvrent un cas non bloquant, rien n'est deviné.
7. Champs de paie des grilles (`0052`) : rien n'est appliqué sans décision. Un RIB ne va jamais à plusieurs employés, et aucune valeur déjà présente n'est remplacée.
8. Trois écrans serveur « Cas à trancher » (Commercial, Finances, Paie). La décision est appliquée en rejouant la migration, dans une transaction auditée.
9. Scripts du prestataire `rapport-a-blanc-1f.js` / `controles-apres-1f.js`, alignés sur les migrations par un test. L'annexe 1f de la procédure de basculement est écrite.
10. Suite complète verte à chaque étape (1 353 tests à B10) ; écrans F1 à F6 faits, 13 parcours e2e nouveaux (70 au total) : 3 passages complets verts (70 passed ×3).

## 0. Décisions prises pendant la sous-branche

**17/12 (validation du plan)** :
- reprise : une fiche par valeur normalisée distincte, valeurs proches en cas `TIERS_PROCHE` non bloquant ;
- `terrain.site.clientObligatoire` passe à `true` à l'écran Seuils et listes quand plus aucun site actif n'est sans client ; `contratObligatoire` reste `false` ;
- bulletin : serveur et écran de la grille seulement, l'écran de calcul reste une dette du lot Paie ;
- `0052` : IPRES et CSS en EMPLOYEUR ou IGNORER seulement ; RIB et banque en EMPLOYE seulement si un seul employé actif est rattaché (sinon 409) ; jamais de valeur remplacée ;
- DIRECTION en VALIDATION sur `commercial.contrats`, en plus du Responsable Commercial en TOUT.

**18/12** : le texte client ou fournisseur de la requête est ignoré partout. Le contrat d'un site se pose après la création du site et doit lister ce site.

**21/12, proposition A** (règle de 1g : un compte migré garde exactement ses décisions) :
- dans `MigrationDroitsIT`, le `DELETE` de la grille est déclaré remplacé par la désactivation (comme en 1d et 1e) ;
- un contrôle vérifie, compte par compte, que programmer une version donne la même décision que l'ancienne modification de la grille (`ROUTES_EQUIVALENTES`) ;
- dans `ConversionDroitsAvant1g`, la case `rh.grilleSalariale` donne TOUT, comme `rh.calculBulletin` (test `ConversionDroitsAvant1gTest`).

**Contrepartie** : le porteur de cette case peut aussi **annuler une version future**. La revue des profils `MIGRE-*` (ChangeUnit `0028`) permet à la Direction de resserrer après la bascule. Le compteur de requêtes Mongo sans horloge (`EcouteurCommandesMongo`) a été accepté le même jour.

## 1. Backend : ce qui a été fait (B1 à B10)

| Étape | Commit | Contenu |
|---|---|---|
| C0 | `a53dfbf` | `docs/refonte/outillage.md` : durcissement CI du 17/12. Les sous-branches ne lisent pas le cache de `refonte/v3`, et rien n'est préchauffé sur `main` ni `master` |
| B1+B2 | `a7ac600` | Clients (`/api/commercial/clients`) et fournisseurs (`/api/finances/fournisseurs`) : codes `CLI-`/`FRS-`, NINEA et raison sociale normalisée uniques (409 `DOUBLON`), `@Version`, audit, désactivation motivée en TOUT (409 `TIERS_UTILISE`) ; `/api/referentiels/clients` et `/fournisseurs` ; `ReferentielClientLecture` / `ReferentielFournisseurLecture` ; droits `commercial.*`, `finances.fournisseurs`, `referentiels.clients/fournisseurs` ; liste `entreprise.conditionsPaiement` |
| B3 | `c746cc1` | Contrats clients, pièce `CTR` (`/api/commercial/contrats`) : numéro `CTR-AAAA-NNNN` à la validation, terminer et annuler motivés, abandon ; montant sous `CA_SITES` ; un contrat EN_COURS bloque la désactivation du client |
| B4 | `b3b952a` | Site : client lu par identifiant (400 s'il est inconnu ou désactivé), raison sociale recopiée de la fiche ; contrat du même client et qui liste le site (400 `SITE_HORS_CONTRAT`) ; `/api/referentiels/clients/resoudre` pour l'import des sites |
| B5 | `bf891a1` | Stock : bon de sortie CLIENT par `clientId`, chantier `clientId`, bon d'entrée `fournisseurId` (obligatoire pour un achat), article `fournisseurPrincipalId`, filtres et import par identifiant ; consommation regroupée par fiche ; correctif de `CompteurRequetesMongo` |
| B6 | `0aa1267` | Matière première et produit phyto : fournisseur lu dans l'article ; réception chimie `fournisseurId` (défaut = article), dans `ExecuteurTransactionnel` |
| B7 | `002a44c` | Reprise `0049` (clients) et `0050` (fournisseurs) sur le moteur `RepriseTiers` ; natures `CLIENT_TEXTE`, `FOURNISSEUR_TEXTE` ; écrans `/api/commercial/rapprochements`, `/api/finances/rapprochements` ; fusion LIER auditée document par document |
| B8 | `76b19d7` | Grille datée (`0051`), routes des versions, désactivation (DELETE et sursis retirés) ; bulletin à la période (`grilleDateEffet`) ; `DossierEmploye.modePaiement` (`0053`) ; numéros employeur lus dans `entreprise.*` ; proposition A |
| B9 | `e979039` | `0052` (champs de paie à trancher, nature `GRILLE_CHAMP_PAIE`, `/api/paie/grille-salariale/rapprochements`) ; `0054` (profils de départ) ; index `0115` |
| B10 | (ce commit) | Jeu e2e `9106` ; scripts `rapport-a-blanc-1f.js` et `controles-apres-1f.js` (`RapportABlanc1fScriptIT`) ; annexe 1f de `basculement-v3.md` ; `operationId` et tags ; `CLAUDE.md` ; écarts reportés dans la conception ; ce compte rendu |

**B9 en détail (`0052`).**
- Un cas par valeur non vide de `paieOrigine` et par grille ; l'objet du cas est `<grilleId>:<champ>`. Les employés actifs rattachés (`categorieCode`, statuts ACTIF, EN_PERIODE_ESSAI, SUSPENDU) sont donnés en candidats.
- n° IPRES et n° CSS : EMPLOYEUR écrit une version du paramètre employeur datée du 01/01/2000, refusée (`CONFLIT_CHAMP`) si une autre valeur est déjà décidée. Sinon IGNORER ; EMPLOYE est refusé.
- RIB et banque : EMPLOYE seulement avec un seul employé actif. Avec plusieurs : 409 `PLUSIEURS_EMPLOYES` ; avec aucun : 409 `AUCUN_EMPLOYE`. Une valeur déjà présente dans `modePaiement`, ou encore dans l'ancien `rib`/`banque` (la `0053` passe après), n'est jamais remplacée (`CONFLIT_CHAMP`).
- Le fichier `0052-grille-champs-paie.csv` désigne la grille par son id **ou son code** (`MGCP-GA:rib;EMPLOYE;;drh;2026-12-21`). Une ligne refusée part au rapport et rouvre le cas avec le motif du refus, sans arrêter le démarrage.
- Un champ appliqué quitte `paieOrigine`, qui est retiré quand la grille est soldée.
- L'écran enregistre la décision, rejoue la migration et trace au journal : le cas, la grille (masquée) et le mode de paiement de l'employé (masqué), dans une transaction.

## 2. Migrations : rapports sur les jeux de test

Tous les jeux sont construits dans les tests (Testcontainers) ; aucun ne dépend du serveur. Chaque migration est rejouée sans effet dans son test, et une base déjà migrée n'écrit aucun rapport (`MigrationsIT`).

| ChangeUnit | Test | Ce qui est vérifié |
|---|---|---|
| `0049` | `MigrationClientsIT` (6) | une fiche par valeur normalisée, la plus fréquente donne la raison sociale ; `clientId` sur sites, bons CLIENT et chantiers ; `TIERS_PROCHE`, `TIERS_AMBIGU` ; LIER = fusion (documents déplacés, fiche désactivée), bloquée par un contrat ; décisions du fichier par id ou code ; rejeu sans effet |
| `0050` | `MigrationFournisseursIT` (5) | mêmes règles ; renommage `fournisseur` → `fournisseurOrigine` sans écraser un `fournisseurOrigine` présent (`fournisseurNonRepris`) ; fournisseur de l'extension repris par l'article, sinon `FOURNISSEUR_DIVERGENT` ; `0043`/`0044` rejouées après la `0050` |
| `0051`, `0053` | `MigrationGrilleIT` (3) | version du 01/01/2000, `paieOrigine` ; `modePaiement` sans rien remplacer ; **bulletins existants (brouillon, validé, payé) identiques** après les deux migrations (document brut et lecture par l'entité) |
| `0052` | `MigrationGrilleChampsPaieIT` (7) | rien sans décision ; RIB refusé à plusieurs employés ou à personne ; un seul employé : RIB et banque recopiés, audit masqué ; valeur présente jamais remplacée ; IPRES/CSS : EMPLOYEUR seulement, conflit entre deux valeurs ; **ordre réel 0051 → 0052 → 0053 avec un fichier de décisions présent au premier démarrage** ; base sans `paieOrigine` sans rapport |
| `0054` | `ProfilsTiersMigrationIT` (1) | droits Commercial, Finances et référentiels relevés aux profils de départ, jamais baissés |
| `0115` | `IndexesAttendusIT` (136 index), `DetecterDoublonsScriptTest` | 16 index, dont 5 uniques ajoutés à `detecter-doublons.js` |

**Scripts du prestataire (B10).**
- **Rapport à blanc** : `ops/mongo/rapport-a-blanc-1f.js` rejoue en mémoire, dans l'ordre du basculement et sans rien écrire, les règles de `0049` à `0053`. Par exemple, le fournisseur qu'une matière première donne à son article est vu par la reprise des articles.
  - Il sort des comptages, des motifs et cinq références `[avant]` : valeur du stock, nombre de bulletins, sommes des bruts et des nets, bulletins avec un RIB.
  - Ses lignes `[0052]` aident à préparer les décisions (un employé actif, plusieurs, aucun ; nombre de valeurs IPRES et CSS distinctes).
- **Contrôles d'après** : `ops/mongo/controles-apres-1f.js` vérifie 7 lignes à 0, dont aucune référence vers une fiche inexistante et aucun site hors de la liste de son contrat. Il vérifie aussi 17 lignes égales au rapport à blanc, dont `grillesSansRegimeIpres` (grilles que l'écran refusera d'enregistrer, à compléter par les RH avant ou juste après le basculement).
- **Test d'alignement** : `RapportABlanc1fScriptIT` joue les deux scripts par `mongosh`, et les migrations entre les deux, sur un jeu qui exerce chaque règle. Il compare ligne par ligne au rapport de chaque migration et refuse une clé de rapport inconnue du rapport à blanc.
  - Cette garde a trouvé un défaut pendant l'écriture : le script annonçait `paieOrigineNumeroIpres` là où le rapport écrit `paieOrigineNumeroipres`, et les deux côtés valaient 0 sans erreur.
  - Sorties : `build/rapports-1f/`.
- **Limite connue** : en production, les matières premières et les produits phyto n'ont pas encore d'article au moment du rapport à blanc. Elle est comptée (`extensionsSansArticle`) et écrite dans l'annexe.

## 3. Tests

| Classe | Tests | Objet |
|---|---|---|
| `ClientsIT`, `FournisseursIT` | 4 + 4 | fiches, codes, doublons, désactivation (409 `TIERS_UTILISE`), condition de paiement facultative |
| `ContratsClientsIT` | 5 | brouillon, validation numérotée, instantanés, sites contrôlés, montant sous `CA_SITES` (masqué, 403 `CHAMP_SENSIBLE`), fin, annulation, abandon, périmètre |
| `ReferentielClientIT` | 4 | critère 2 : un client créé se sélectionne dans le bon de sortie, le chantier et la fiche site |
| `ReferentielFournisseurIT` | 1 | critère 3 : un fournisseur se sélectionne dans le bon d'entrée et la réception chimie |
| `TiersStockIT` | 4 | critère 5 : aucun nouveau document ne porte un tiers en texte seul ; consommation par fiche ; import des articles |
| `TiersChimieIT` | 3 | fournisseur lu dans l'article, réception par identifiant |
| `GrilleDateeIT` | 6 | versions, annulation, mois verrouillé, `PUT` sans rémunération, niveaux et champ sensible, désactivation, recherche serveur |
| `BulletinGrilleDateeIT` | 3 | critère 4 : un bulletin d'un mois passé prend le salaire de ce mois ; une version ultérieure ne touche pas un bulletin calculé |
| `RapprochementTiersSecuriteIT`, `RapprochementGrilleSecuriteIT` | 1 + 1 | 401, 403, LECTURE pour lister, VALIDATION pour décider |
| `ConversionDroitsAvant1gTest` | 3 | proposition A |
| Migrations | 23 | voir §2, plus `RapportABlanc1fScriptIT` (1) |
| `E2eSeedIT` | (assertions ajoutées) | jeu `9106` : comptes, fiches, contrat, grille à deux versions, cas ouverts par les migrations |

Tests existants adaptés : `MigrationDroitsIT` (routes remplacées et équivalentes, 0 écart non admis), `MigrationsIT` (migrations ponctuelles), `IndexesAttendusIT`, `RoutesSuppressionIT` et `SuppressionsInterditesArchTest` (sursis « 1f » retirés), tests Stock existants sur des fiches d'essai (`TiersDeTest`).

## 4. Contrats d'API modifiés (à annoncer au front)

- **Nouveaux** :
  - `/api/commercial/clients` et `/api/finances/fournisseurs` : liste `q`, `statut` (clients), `actif`, page ≤ 200 ; fiche, création, modification ; `/desactiver {motif}` et `/reactiver` en TOUT.
  - `/api/commercial/contrats` : création et modification en brouillon ; `/valider`, `/terminer`, `/annuler` en VALIDATION ; `/abandonner`.
  - `/api/referentiels/clients` (+ `/resoudre?raisonSociale=`) et `/api/referentiels/fournisseurs`.
  - Cas à trancher : `/api/commercial/rapprochements`, `/api/finances/rapprochements` et `/api/paie/grille-salariale/rapprochements` (`GET` liste et fiche, `POST /{id}/decider`).
- **Site** : `clientId` (raison sociale lue dans la fiche, texte envoyé ignoré), `contratClientId` (posé après la création, 400 `SITE_HORS_CONTRAT`).
- **Stock** :
  - bon de sortie CLIENT : `destinataire.clientId` obligatoire (400) ;
  - chantier : `clientId` ;
  - bon d'entrée : `fournisseurId` (obligatoire pour `ACHAT_FOURNISSEUR`) ;
  - article : `fournisseurPrincipalId` ;
  - filtre `fournisseurId` de la liste des articles et des suggestions d'approvisionnement ;
  - le texte envoyé (`clientNom`, `client`, `fournisseur`, `fournisseurPrincipal`) est ignoré.
- **Chimie et phyto** : `fournisseurId`/`fournisseur` des matières premières et des produits phyto en lecture seule (lus dans l'article) ; réception `fournisseurId`.
- **Grille** :
  - `versions[]` en lecture ;
  - `POST /{id}/versions {dateEffet, salaireBase, primes, indemnites, motif}` (SAISIE) et `POST /{id}/versions/{n}/annuler {motif}` (VALIDATION) ;
  - `/desactiver` et `/reactiver` (TOUT, 409 `GRILLE_UTILISEE`) ; `DELETE` supprimé ;
  - le `PUT` refuse une rémunération différente (400) ;
  - le front envoyait `avances` au lieu de `avancesSurSalaire` et appelait un `PATCH /actif` absent : à corriger en F4.
- **Employé** : `modePaiement {type VIREMENT/CHEQUE/ESPECES/MOBILE_MONEY, compte, banque}` remplace `rib`/`banque`, sous `SALAIRES`.
- **Bulletin** : `grilleDateEffet`, `numeroIpresEmployeur`, `numeroCssEmployeur` en lecture ; n° IPRES/CSS et mode de paiement lus dans l'employé.
- **`operationId` explicites** ajoutés sur les contrôleurs dont les données changent : bons d'entrée et de sortie, chantiers, consommation, approvisionnement, réceptions chimie, sites. Leur client généré change de noms de fonctions en F1.
- **Codes** : 409 `TIERS_UTILISE`, `DOUBLON`, `GRILLE_UTILISEE`, `VERSION_EN_VIGUEUR`, `PLUSIEURS_EMPLOYES`, `AUCUN_EMPLOYE`, `CONFLIT_CHAMP` ; 400 `SITE_HORS_CONTRAT` ; 422 `DATE_EFFET_PASSEE`.

## 5. Écarts avec le plan

Tous signalés à leur étape, et reportés dans la conception (section 1f, « Réalisation »).

1. **B1 et B2 en un seul commit** (`a7ac600`).
2. **Liste `entreprise.conditionsPaiement`** (et non `finances.conditionsPaiement`), livrée vide ; la condition de paiement est facultative (accepté).
3. **Référentiel client sans périmètre** : un client n'a pas de site propre à filtrer.
4. **Terminer un contrat** publie `PIECE_MODIFIEE` (il n'y a pas d'événement « terminé »).
5. **`CA_SITES`** : aucun profil de départ ne le reçoit (droits sensibles jamais par défaut, 1g). **Recommandation à la Direction : donner `CA_SITES` au Responsable Commercial, qui négocie et valide les contrats.**
6. **Site (B4)** :
   - la raison sociale du site est ignorée en écriture jusqu'à F3 (l'écran actuel crée des sites sans raison sociale) ;
   - le contrat est refusé à la création du site, posé ensuite, et doit lister le site.

   Avec `contratObligatoire = true`, le parcours serait : site créé inactif, puis listé dans le contrat, puis contrat posé, puis réactivation. Mais **`contratObligatoire` ne peut pas passer à `true` avant le lot 5**, car ajouter un site à un contrat en cours est un avenant. C'est écrit dans le libellé du paramètre et dans la conception (D8).
7. **Texte ignoré partout (B5)** : les écrans actuels des bons d'entrée d'achat et des bons de sortie CLIENT échouent (400) jusqu'à F3 ; l'import des articles rattache le fournisseur par raison sociale côté serveur ; le filtre texte des articles est conservé à côté du filtre `fournisseurId`.
8. **Matière première et phyto (B6)** : le fournisseur n'est plus saisissable sur la fiche ; il se choisit sur l'article.
9. **Reprise (B7)** :
   - motif `TIERS_AMBIGU` ajouté (raison sociale déjà portée par plusieurs fiches) ;
   - `CREER` refusé dans les fichiers de décisions des tiers ;
   - fusion bloquée pour une fiche sous contrat (409 `TIERS_UTILISE`) ;
   - un site sans raison sociale n'est compté par la `0049` que dans un rapport qu'elle écrit de toute façon (base déjà migrée : aucune écriture) ; le contrôle du prestataire le compte toujours ;
   - les `0043`/`0044` lisent aussi `fournisseurOrigine`, pour être rejouables après la `0050`.
10. **Grille (B8)** :
    - le `PUT` refuse une rémunération différente (400) ;
    - une grille créée a sa première version au mois courant (suivant si verrouillé) ;
    - prêts, avances et retenues ne sont pas datés ;
    - le critère 4 est dans `BulletinGrilleDateeIT`, car le `BulletinPeriodeIT` existant teste les taux datés ;
    - proposition A (§0).
11. **Champs de paie (B9)** : motif et 409 `AUCUN_EMPLOYE` ajoutés, car le libellé de `PLUSIEURS_EMPLOYES` serait faux sans aucun employé. Les tests de la `0052` sont dans `MigrationGrilleChampsPaieIT` (et non `MigrationGrilleIT`), pour garder ce fichier lisible.
12. **Critère 1 (« fichiers de décisions validés »)** : aucun fichier n'est livré, faute d'accès aux données. Le format est validé par les tests : id ou code, ligne refusée rapportée, fichier présent au premier démarrage. Les cas `TIERS_PROCHE` et `CHAMP_PAIE_A_TRANCHER` ne bloquent pas le démarrage et se tranchent à l'écran après le basculement.
13. **Scripts (B10)** : limite des extensions sans article (§2).
14. **Correctif de test (B5)** : `CompteurRequetesMongo` comptait 0 lecture au lieu de 3 dans la suite complète du 18/12 (horloge du poste et du conteneur décalées pour le filtre du profileur). Il lit d'abord `hello.localTime`. En B8, il est remplacé par un écouteur de commandes sans horloge (`EcouteurCommandesMongo`).

## 6. Exploitation

Annexe 1f de `docs/exploitation/basculement-v3.md` :
- avant le basculement : `rapport-a-blanc-1f.js` ;
- les migrations `0049` à `0054` et l'index `0115` ;
- les fichiers de décisions facultatifs ;
- ce qui est attendu dans `rapports-migrations.txt` ;
- après le démarrage : `controles-apres-1f.js` (7 lignes à 0 ; 17 lignes égales au rapport à blanc, dont les grilles sans régime IPRES, la valeur du stock et les quatre lignes des bulletins, qui ne doivent pas bouger) ;
- la vérification fonctionnelle et le passage de `clientObligatoire` à « oui » quand `sitesActifsSansClient` vaut 0 ;
- le retour arrière par la sauvegarde complète.

La liste des résultats à renvoyer est complétée.

## 7. Ce qui reste et questions

- **Avant le basculement** : quelques jours avant, le prestataire joue `rapport-a-blanc-1f.js` sur la production. À partir de ce rapport, les métiers préparent les fichiers de décisions pour réduire les cas à trancher à l'écran : RH pour `0052-grille-champs-paie.csv`, Commercial pour `0049-clients-reprise.csv`, Finances pour `0050-fournisseurs-reprise.csv` (annexe 1f).
- **Direction** :
  - remplir les conditions de paiement (Paramètres › Seuils et listes) ;
  - fournir la liste des contrats clients et des sites à valider (CDC §14, §16) ;
  - décider s'il faut donner `CA_SITES` au Responsable Commercial ;
  - après la bascule, trancher les cas des tiers et des champs de paie ;
  - revoir les profils `MIGRE-*` (`0028`) pour resserrer la grille si besoin.
- **Lot 5** : montant mensuel obligatoire à la validation (facturation), avenants, puis `contratObligatoire = true`.
- **Lot Paie** : écran de calcul du bulletin, qui calcule dans le navigateur et appelle une route absente ; datation des prêts, avances et retenues.
- **Doublon signalé** : `app-selecteur-site` existe en deux exemplaires côté front (Terrain et Stock).
- **Front** : fait (§9). Reste à poser la mention « — masqué » sur les champs `@Sensible` des écrans de paie (bulletins, déclarations), comme prévu en 1g écran par écran.

## 8. Commits et suite complète

Suite complète lancée par l'utilisateur (`./gradlew test --rerun-tasks`), puis lue dans `build/test-results` :

| Étape | Tests | Échecs |
|---|---|---|
| B1+B2 | 1 294 | 0 |
| B3 | 1 300 | 0 |
| B4 | 1 305 | 0 |
| B5 | 1 310 | 0 (après le correctif de `CompteurRequetesMongo` : 1 échec au premier passage) |
| B6 | 1 313 | 0 |
| B7 | 1 325 | 0 (1 échec au premier passage, `MigrationsIT` : rapport écrit sur une base déjà migrée, corrigé) |
| B8 | 1 341 | 0 (test des bulletins existants ajouté, puis nouvelle suite) |
| B9 | 1 352 | 0 (220 classes, 0 ignoré) |
| B10 | 1 353 | 0 (221 classes, 0 ignoré) |

Aucun push, aucune fusion. Rien sur `main` ni `master`.

## 9. Phase F : écrans (front)

### 9.1 Étapes

| Étape | Contenu |
|---|---|
| F1 | Contrat `openapi/pointic-api.json` réexporté (`ContratOpenApiExportIT`) et commité ; client généré étendu aux tags `commercial` et `finances` (`paie` et `stock` y étaient). `operationId` explicites ajoutés côté serveur sur `ComptesController` et `ProfilsController` (§9.2). |
| F2 | Commercial › **Clients** et Finances › **Fournisseurs** (un composant, nature par la route) : recherche serveur, filtre de statut, fiche avec contacts, code jamais saisi, désactivation motivée en TOUT (`desactivation-dialog`, 409 `TIERS_UTILISE` affiché), réactivation. Commercial › **Contrats clients** : liste, brouillon modifiable, sites du client, valider (enregistre puis valide), terminer et annuler motivés, abandonner ; montant envoyé seulement avec `CA_SITES`. Menus et garde (`commercial.clients`, `commercial.contrats`, `finances.fournisseurs`). |
| F3 | Sélecteur commun `app-selecteur-tiers` (recherche serveur, id exposé) dans la fiche site (client, puis contrat en modification), les bons d'entrée d'achat (fournisseur obligatoire) et de sortie CLIENT, le chantier, l'article, la réception chimie ; import des sites : raison sociale résolue par `/api/referentiels/clients/resoudre` (aucune ou plusieurs fiches = ligne refusée) ; matière première et produit phyto : fournisseur lu dans l'article. **Les écrans du bon d'entrée d'achat et du bon de sortie CLIENT refonctionnent.** |
| F4 | Grille des salaires : rémunération en lecture hors préparation d'une version datée (1er d'un mois, motif), historique des versions (en vigueur, programmée, remplacée, annulée), annulation d'une version future (VALIDATION), désactivation / réactivation ; champ `avancesSurSalaire` corrigé, `DELETE` et `PATCH /actif` retirés. Fiche employé : n° IPRES et CSS, mode de paiement (compte, banque), envoyés seulement avec `SALAIRES`. |
| F5 | « Cas à trancher » clients et fournisseurs (fusion, tiers distincts, fournisseur divergent ; la fiche en cause n'est jamais proposée comme fiche gardée) et champs de paie des grilles (actions rendues par le serveur, valeur masquée sans `SALAIRES`). |
| F6 | Cinq parcours e2e (§9.3), `docs/tests/e2e.md` et `CLAUDE.md` du front, ce compte rendu. |

### 9.2 Corrections faites pendant la phase F

- **`operationId` implicites** : la régénération du client renommait `creer6`, `modifier5`… des écrans Comptes et Profils (numérotation de springdoc décalée par les nouveaux contrôleurs). Noms explicites posés sur les 16 routes des deux contrôleurs (`listerComptes`, `creerProfil`…), appels du front renommés. Commit backend séparé, après la suite complète (§9.6).
- **Grille, avances** : le formulaire envoyait `avances`, que le serveur ne lit pas (`avancesSurSalaire`) : les avances saisies étaient perdues. Le calcul de bulletin du navigateur lisait le même mauvais champ.
- **Liste des grilles** : « Supprimer » et la bascule d'état appelaient `DELETE` et `PATCH /actif`, absents du serveur depuis 1f (404).
- **Parcours des bons** : la création d'un bon d'achat (fournisseur obligatoire depuis B5) et d'un bon de sortie CLIENT (texte ignoré) échouait ; les parcours choisissent désormais « Fournisseur essai Chimie » et « Client essai Alpha » (jeu `9106`).
- **Grille, salaire de base hors de la zone « Rémunération »** (passage e2e 1 du 22/12, `grille-salariale.spec.ts:46`, « élément introuvable ») : l'écran était ouvert et le salaire visible (grisé), mais le champ était rangé dans « Informations générales », loin du bouton « Programmer une nouvelle version » qui le déverrouille. Champ déplacé dans la carte « Rémunération » (même contrôle, même `id`), sans attente fixe ; fichier rejoué seul sur une base neuve : 3/3. `--repeat-each` impossible : le parcours 1 annule la seule version programmée du jeu, le parcours 2 ajouterait une seconde version au même mois.
- **Lint strict des fichiers touchés** : 35 problèmes anciens corrigés (labels reliés à leurs champs dans la fiche site, la réception chimie et le chantier, `any` retirés).

### 9.3 Parcours e2e

| Fichier | Vérifie |
|---|---|
| `referentiel-client.spec.ts` | client créé avec un code `CLI-` du serveur, retrouvé par la recherche ; raison sociale déjà prise (casse et espaces ignorés) refusée ; prospect désactivé avec un motif puis réactivé |
| `referentiel-fournisseur.spec.ts` | fournisseur créé (`FRS-`), NINEA déjà pris refusé ; désactivé (motif), visible avec les inactifs, réactivé |
| `contrat-client.spec.ts` | Responsable Commercial (sans `CA_SITES`) : montant masqué, brouillon validé, « En cours », numéro `CTR-<année>-NNNN` ; Directrice : nouveau contrat avec montant, enregistré puis abandonné |
| `grille-salariale.spec.ts` | revalorisation programmée annulée avec un motif, version en vigueur sans « Annuler » ; nouvelle version au 1er d'un mois futur ; grille reprise non désactivable (409 `GRILLE_UTILISEE`) |
| `cas-a-trancher-tiers.spec.ts` | Commercial : hôtels proches fusionnés, listés dans « Traités » ; Finances : fournisseurs proches distincts ; RH : n° IPRES → employeur (« employé » non offert), RIB → le seul employé rattaché |

Parcours existants portés : `bon-entree`, `bon-sortie-annulation`, `abandon-brouillon`, `motif-trop-court` (aide `e2e/parcours/bons.ts`).

### 9.4 Contrats d'API

Seul changement serveur : les `operationId` explicites de `ComptesController` et `ProfilsController` (noms seulement, chemins et corps inchangés).

### 9.5 Écarts avec le plan

- **Un seul sélecteur** `app-selecteur-tiers` (`nature="client|fournisseur"`) au lieu de `app-selecteur-client` et `app-selecteur-fournisseur` : même code, testids internes communs avec le sélecteur d'article (`selecteur-recherche`, `selecteur-option`).
- **Approvisionnement automatique** non touché : il ne fait que filtrer et imprimer, et le serveur accepte encore le filtre texte.
- **Import des articles** non touché : le serveur y résout déjà le fournisseur par sa raison sociale.
- **Fiche employé** : pas de parcours e2e pour le mode de paiement (fiche `E2E-P01` minimale dans le jeu) ; couvert par Jest (envoi avec et sans `SALAIRES`).

### 9.6 Mesures

| Mesure | Résultat (22/12/2026) |
|---|---|
| `npm run e2e` | passage 1 : 69/70 (salaire hors de la zone « Rémunération », §9.2, corrigé) ; `grille-salariale.spec.ts` seul après correction : 3/3 ; puis, sur front `6716733` / back `38e4e50`, 70 parcours dans 32 fichiers (57 + 13 nouveaux) : **passage 1 « 70 passed », passage 2 « 70 passed », passage 3 « 70 passed »** |
| `npm run test:ci` (Jest) | **77 suites, 512 tests, 0 échec** (468 avant 1f) |
| `ng build` | vert |
| `npm run lint:modifies` | vert |
| `./gradlew test --rerun-tasks` (backend, `operationId` comptes et profils) | **221 classes, 1 353 tests, 0 échec, 0 ignoré** |

**Commits de la phase F (front)** : `d9362ea` (F1), `1aad46d` (F2), `d4b8e56` (F3), `ce3a0cf` (F4), `ed6bbbe` (F5), `9996e6a` (F6), puis la correction du salaire dans la zone « Rémunération ». **Rien n'est fusionné ni poussé.**

### 9.7 Écrans à retester (recette)

Commercial › Clients, Contrats clients, Cas à trancher clients ; Finances › Fournisseurs, Cas à trancher fournisseurs ; fiche site (client et contrat) et import des sites ; bon d'entrée d'achat, bon de sortie CLIENT ; chantier ; fiche article ; réception chimie ; matière première et produit phyto (fournisseur en lecture) ; grille des salaires (versions, désactivation), champs de paie à trancher ; fiche employé (paie) avec et sans `SALAIRES` ; Paramètres › Comptes et Profils (noms d'opérations changés).


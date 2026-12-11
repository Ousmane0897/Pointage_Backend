# Lot 1 — Sous-branche 1d : référentiels employé et site

Branche `refonte/v3-1d-employes`, créée le 09/12/2026 dans les deux dépôts depuis `refonte/v3` à jour (backend `6b6e34e`, front `9cf9b45`). Elle met en œuvre la conception `docs/refonte/lot-1-conception.md` : D8 pour l'employé et le site, §3.1, §3.2, section 1d. Elle reprend aussi ce que 1g a laissé à 1d (`docs/refonte/1g-droits.md` §8). Lignes F001 (employé, site) et F023. Plan validé le 09/12, avec les décisions du §1.

> **Compte rendu final** (11/12/2026). Phase 0 aux §1 à §3 ; backend B1 à B7, B9, B10 (point d'arrêt après B6, validé le 10/12) aux §4 à §10 ; phase F (écrans) au §11. B8 et le formateur interne partent en 1d-2. Rien n'est fusionné ni poussé.

### Résumé en 10 lignes

1. La fiche du Personnel (`dossiers_employes`) est la seule source de l'identité ; le module legacy `EmployeComplet` / `Employe` est supprimé, ses collections rapprochées puis archivées (`0032`, `0033`), sans aucune fusion automatique.
2. Référentiel site : `clientId`, `contratClientId`, `superviseurId`, `version` ; plus de suppression mais une désactivation motivée ; obligation du client et du contrat derrière deux paramètres datés (`false` jusqu'à 1f).
3. Les affectations RH désignent leur site par `siteId` (`0030`, l'ancien libellé gardé dans `siteLibelleOrigine`) ; le périmètre filtre sur `affectations.siteId`.
4. Fiches : téléphone normalisé `+221…`, index unique `telephone_unique` ; doublons (téléphone, nom et date de naissance, matricule, agentId) rapportés sans fusion (`0031`).
5. Les anciens comptes `aRelier` de 1g sont rattachés par règle sûre (matricule, e-mail, téléphone, sans contradiction) ; le reste se tranche à l'écran (`0034`). Tous les comptes migrés changent de mot de passe à la première connexion (correctif `0025`).
6. Ce que la reprise ne tranche pas va dans `rapprochements` et dans deux écrans : « Rapprochement des comptes » (`parametres.utilisateurs` VALIDATION) et « Cas à trancher » du Personnel (`rh.dossierEmploye` VALIDATION) ; une décision sur un compte DIRECTION ou ADMIN est réservée à DIRECTION.
7. Projection d'identité `IdentiteEmployeDto` (`/api/referentiels/employes`) pour Stock, Terrain et Chimie ; téléphone et e-mail sous la règle fixe `COORDONNEES` (RH, la personne, son supérieur, un compte Terrain qui couvre son site).
8. Prestataire : inventaire, rapport à blanc et contrôles après migration (`ops/mongo/*-1d.js`), vérifiés contre les migrations par `RapportABlanc1dScriptIT` ; annexe 1d de `basculement-v3.md`.
9. Front : client généré des référentiels et des rapprochements, affectations par `siteId`, sélecteurs sur le référentiel, deux écrans de décision, désactivation des sites, coordonnées « — masqué » ; 7 nouveaux parcours e2e dans 4 fichiers, dont l'alerte escaladée traitée par la Directrice (dette de 1g).
10. Mesures : voir §11.6.

## 0. Rappel de la conception (section 1d)

- **Objectif** : la fiche du Personnel est la seule source de l'identité d'une personne (propriétaire unique, CDC §3). D8 pour l'employé et le site, §3.1, §3.2. Suppression du module `EmployeComplet` et de la synchronisation avec `employes`.
- **Lignes** : F001 (employé, site), F023 (reprise des données avec contrôles).
- **Critères d'acceptation** :
  1. migrations §3.1 et §3.2 jouées sur des jeux de données construits dans les tests (cas univoques, ambigus, orphelins, conflits) : rejets attendus rapportés, 0 cas non résolu une fois les décisions appliquées, rejeu sans effet ; procédure du rapport à blanc écrite pour le prestataire ;
  2. `ReferentielEmployeIT` : un employé créé dans RH est lisible par Stock, Terrain et Chimie, avec le masquage selon le profil ;
  3. `ReferentielSiteIT` : un site créé est sélectionnable dans RH (affectation par `siteId`), Stock et Terrain ; création refusée sans `clientId` ; `contratObligatoire` respecté quand il est activé ;
  4. index uniques `matricule`, `agentId`, `telephone` et `sites_clients.code` créés ;
  5. `/api/employe-complet` absent (`RoutesPubliquesIT` et test de route).
- **Repris de 1g** :
  - rapprochement des comptes `aRelier` par une règle sûre (matricule, puis e-mail, puis téléphone), sinon par l'écran de rapprochement réservé à `parametres.utilisateurs` ;
  - projection unique de l'identité, masquée et filtrée par périmètre, à la place de `DossierEmployeResumeDto` ;
  - inventaire et convergence des doublons d'identité.

## 1. Décisions du 09/12

| Sujet | Décision |
|---|---|
| Base dev vide | Comptage fait quand même. Les vrais chiffres viendront de `ops/mongo/inventaire-identites.js`, joué par le prestataire. |
| `clientId` du site | Obligation pilotée par le paramètre daté `terrain.site.clientObligatoire` (`false` jusqu'à 1f, qui crée le référentiel client), comme `terrain.site.contratObligatoire`. Écart à reporter dans la conception (nommage : voir §6, écart 7). |
| Téléphone | 9 chiffres commençant par 7 ou 3 → `+221…` ; `+221` ou `00221` → normalisé ; tout autre format → conservé dans `telephoneOrigine`, motif `TELEPHONE_NON_NORMALISABLE`. |
| Découpage | La convergence des copies (catégories B et C du §3, migration `0034`) et le formateur interne partent en **1d-2**. |
| Point d'arrêt | Un seul, après B6 (toutes les migrations écrites et testées), avant B7. Pas d'arrêt après la phase 0. |
| Écarts 1, 2, 5, 6 | Acceptés (§6). |
| Écart 3 | Accepté. Contrôle du prestataire : « aucun compte INTERNE sans `employeId` valide, hors cas `A_TRAITER` listés dans `rapprochements` », avec le nombre de cas en attente. |
| Écart 4 | Règle fixe `COORDONNEES` (téléphone, e-mail). Ils sont visibles par la RH (LECTURE sur `rh.dossierEmploye`), par la personne, par son supérieur hiérarchique, et par un compte qui a LECTURE sur un `terrain.*` et dont le périmètre couvre un site d'affectation de l'employé. Le CDC §14 a été vérifié : il ne protège que la géolocalisation, les photos et la santé, il n'est donc pas plus strict. |
| Retour arrière | Valable seulement avant toute saisie dans la V3. Le prestataire garde la sauvegarde complète d'avant le basculement. |

## 2. Inventaire

Sorties complètes : `build/rapports-1d/inventaire-cleanic.txt` et `inventaire-cleanic-e2e.txt` (script `ops/mongo/inventaire-identites.js`, lecture seule, aucune donnée personnelle affichée).

### 2.1 Base dev `cleanic` : comptages

La base est **presque vide** et était restée au niveau de 1b (ChangeUnits 0001 à 0013 et 0101 à 0109) ; rattrapage au §2.5.

| Collection | Documents |
|---|---|
| `dossiers_employes` | 0 |
| `employes_complet` | 0 |
| `employes` | absente |
| `login` (avant 1g) | 1, sans fiche |
| `sites_clients` | 2, sans GPS |
| `stockv2_bons_entree` / `stockv2_bons_sortie` | 4 / 2, sans demandeur ni agent destinataire |
| toutes les pièces RH, Terrain et Chimie | 0 ou absentes |

**Doublons probables** : **0** sur tous les critères (même matricule, même agentId, même téléphone normalisé, même nom + prénom + date de naissance, même e-mail), dans chaque collection et entre collections.

**Base `cleanic_e2e`**, à titre indicatif : 1 fiche, 4 comptes à relier sans fiche correspondante, 1 site sans GPS.

Les comptages de production viendront du prestataire (annexe 1d de `basculement-v3.md`).

### 2.2 Qui porte une identité, qui l'écrit, qui la lit, et quelle clé la relie à la fiche

| Groupe | Collections (classe) | Champs d'identité | Écrit par, et source | Lu par | Clé vers `dossiers_employes` |
|---|---|---|---|---|---|
| Référentiel | `dossiers_employes` (`DossierEmploye`) | matricule, agentId, nom, prénom, date de naissance, téléphone, e-mail, poste, département ; `siteAffecte` et `affectations[].site` **par nom** ; `superieurHierarchiqueNom` (copie) | `DossierEmployeService` (création, modification, import `/bulk`) | tous les modules | — |
| Legacy | `employes_complet` (`EmployeComplet`) ; `employes` (`Employe`, miroir écrit par `EmployeMapper`) | tout : nomComplet, téléphones, agences, chefs | `EmployeCompletService`, depuis la requête | **personne d'autre** (le front n'appelle plus `/api/employe-complet` ; le kiosque lit les fiches) | **aucune** |
| Pointage kiosque | `pointages` (`Pointage`) | codeSecret, prénom, nom, sites | `PointageServices`, depuis la fiche (`findByAgentId`) | `PointagesController`, `PointageCentraliseService`, `RecapitulatifMensuelService` | `agentId` (source tranchée au lot 2) |
| Comptes | `comptes` (`Compte`) | prénom, nom, poste (**copie qui vieillit**), e-mail, téléphone | `GestionComptesService` (depuis la fiche pour INTERNE, depuis la requête pour EXTERNE), migration `0025` | `CurrentUserProvider`, `MoiService`, `AlerteService` | `employeId`, ou `aRelier` |
| Pièces RH copiées depuis la fiche | `conges`, `rh_absences`, `heures_supplementaires`, `bulletins_paie`, `declarations_sociales.lignes`, `contrats`, `documents_employes`, `participations_formation` | matricule, nom, prénom, département, poste | services RH, par `findById(employeId)` | modules RH, `TableauBordRhService` | `employeId` |
| Pièces RH copiées **depuis la requête** | `sanctions`, `besoins_formation`, `evaluations_periodiques` (et `evaluateurNom` libre) | idem | mapper depuis la requête, **sans contrôle** | modules RH | `employeId` non vérifié |
| Texte libre RH | `formations.formateurNom` ; `bulletins_paie.validateurNom` (requête) | nom | requête | RH | aucune |
| Terrain | `terrain_affectations`, `terrain_pointages`, `terrain_interventions`, `applications_phyto`, `terrain_alertes` | employeMatricule, employeNom | `ReferentielRhService.denormalise` (fiche) | services Terrain, PDF, alertes | `employeId` |
| Terrain, clés mêlées | `terrain_controles.controleurEmployeId` (id de fiche **ou** de compte) ; `terrain_evenements_materiel` et `terrain_maintenances_programmees` (`technicienNom`, requête liée à l'entité) | nom | requête ou JWT | Terrain | ambiguë, ou aucune |
| Stock | `stockv2_bons_entree` / `stockv2_bons_sortie` (demandeur, `destinataire.agentId` / `agentNom`) | nom | `BonSupportService`, `ReferentielEmployeStockService` (fiche) | workflow, consommations, notifications | id de fiche |
| Chimie | `production_chimie_ordres_fabrication.operateurResponsable*` (recopié dans `lots.operateurNom`) ; `production_chimie_controles_qualite.controleur*` | nom | **requête, sans contrôle** | Chimie | id non vérifié |
| Auteurs (JWT) | `journal_audit`, `journal_acces`, `evenements_domaine`, `PieceBase`, `parametres`, `listes_choix`, décideurs et validateurs des pièces | nom du compte | `CurrentUserProvider` | journaux, pièces | `compteId` (correct, hors 1d) |
| Personnes externes | `sites_clients.contactPrincipal` et `contactsSecondaires`, `signatureClient` des interventions, `beneficiaireDon`, `destinataire.clientNom` | nom, fonction, téléphone, e-mail | requête | Terrain, Stock | hors Personnel (clients : 1f) |

Constats :
- Une modification de fiche n'est **propagée nulle part**. Le seul événement est `EMPLOYE_SORTI`, qui désactive le compte. Ne sont à jour que les lectures faites en direct sur la fiche : destinataires des congés, récapitulatif, organigramme, effectif par site, responsable des achats.
- Trois sortes d'identifiants portent des noms voisins en `…Id` :
  - id de fiche : `employeId`, `demandeurId`, `destinataire.agentId` ;
  - id de compte : `creeParId`, `decideurId`, `resoluParId`, destinataires d'escalade ;
  - aucun id : formateur, technicien, opérateur chimie, évaluateur.
- Les dossiers référencent les sites **par leur nom**. `FiltrePerimetre.critereEmployes()` doit donc traduire les sites du périmètre en noms, puis chercher ces noms dans `siteAffecte`.

### 2.3 Doublons probables sur la base dev

0 groupe, quel que soit le critère (§2.1). Le script compte aussi, pour la production :
- les fiches legacy qui trouveraient une fiche du Personnel, par critère (agentId, matricule, rapprochement faible, ambigu, orphelin) ;
- les comptes à relier rattachables par critère ;
- les libellés de site rattachables à un seul site, ambigus ou inconnus.

### 2.4 Écrans du front qui saisissent une identité hors de la fiche du Personnel

| Écran | Champs saisis | Analyse |
|---|---|---|
| Paramètres et accès › Comptes, création EXTERNE | e-mail, prénom, nom | Légitime : un compte EXTERNE n'a pas de fiche (D9). |
| RH › Plan de formation | `formateurNom`, en texte libre, même pour un formateur INTERNE | À relier à une fiche (1d-2). |
| Terrain › Sites clients, et import Excel des sites | contacts sur place (nom, fonction, téléphone, e-mail) | Personnes externes, chez le client. |
| Terrain › Fiche d'intervention | signataire côté client | Personne externe. |
| Stock › Bon de sortie, chantier | client destinataire, bénéficiaire d'un don | Tiers (référentiel client en 1f). |

Il ne reste aucun écran du module `employe-complet` : il a été retiré du front avant 1d. Les sélecteurs `selecteur-employe` (Stock) et `selecteur-agent` (Terrain), l'ordre de fabrication chimie et les écrans RH lisent `/api/gestion-personnel/employes` ; les deux sélecteurs partagés n'ont pas de `data-testid`. Les affectations de la fiche choisissent un site dans le référentiel, mais **stockent son nom**.

### 2.5 Rattrapage de la base dev (1c et 1g)

`./gradlew bootRun` le 09/12, code de `refonte/v3` (la branche 1d n'avait alors que de la documentation), contre `cleanic`. Journaux dans `build/rapports-1d/bootrun-cleanic*.log`.

- **ChangeUnits** : 0014 à 0028 et 0110 à 0112, toutes `EXECUTED`, sans erreur (1,4 s au total).
- **Premier démarrage** : échec après les migrations, parce que le port 8080 est déjà pris par le conteneur Docker local `springboot-backend` (image `projetsencours-springboot`), laissé tel quel. Relancé sur `--server.port=8091` : démarré en 29 s.
- **Rapport de `0025`** :

  | Compteur | Valeur |
  |---|---|
  | `comptesCrees` | 1 |
  | `directrice` | 1 |
  | `profilsMigres` | 0 |
  | `aRelier` | 1 (compte de la Directrice, aucune fiche en base, e-mail masqué) |
  | rejets | 0 |
  | remarques | 0 |

  Pour `0026` : `login` est devenu `archive_login` (1 document).
- **Compte obtenu** : INTERNE, actif, profils DIRECTION + ADMIN, `mustChangePassword = true`, sans `employeId`. Depuis la décision du 10/12, c'est la règle pour **tous** les comptes migrés par la `0025` (correctif `fix(1g-0025)`) ; la base dev, déjà passée par la 0025, n'est pas reprise (la connexion locale est gérée par l'utilisateur).
- **Connexion du compte Direction : non vérifiée (401).** `SUPERADMIN_EMAIL` du `.env` n'est **pas** l'e-mail de l'ancien super-admin migré, et `AmorcageSuperadmin` ne crée rien puisqu'un compte DIRECTION actif existe déjà. Le compte migré garde le mot de passe de l'ancien `login`, que l'équipe ne connaît pas. Aucune modification faite sur la base pour contourner cela. À trancher : voir le §5.

## 3. Plan de convergence

| Catégorie | Règle | Où |
|---|---|---|
| A. Instantanés autorisés par D8 (pièces RH, Terrain, Stock) | Gardés sous leurs noms de champs actuels, pour ne pas casser les contrats. Toujours écrits par le serveur depuis la fiche, jamais depuis la requête. Le regroupement dans un sous-objet `instantane` est reporté aux lots de chaque module. | 1d (vérification), lots des modules |
| B. Identité prise dans la requête | `Sanction`, `BesoinFormation`, `EvaluationPeriodique` (évalué ; évaluateur par `evaluateurId`), OF (`operateurResponsableId`), contrôle chimie (`controleurId`), technicien du matériel : id validé, nom copié depuis la fiche, 400 si la fiche n'existe pas. Formateur : `formateurEmployeId` si INTERNE, texte libre si EXTERNE. Validateur du bulletin : JWT. | **1d-2** |
| C. Copies qui vieillissent | `Compte.prenom/nom/poste` lus depuis la fiche pour INTERNE et AGENT ; `superieurHierarchiqueNom` et `siteAffecte` calculés par le serveur ; `terrain_controles` sépare la fiche du contrôleur et le compte qui saisit. | `siteAffecte` en 1d (B3) ; le reste en **1d-2** |
| D. Legacy | `employes_complet` et `employes` rapprochés (§3.1), puis archivés (`archive_*`) ; module supprimé. | 1d (B5) |
| E. Personnes externes | Hors règle (ce n'est pas le Personnel). | clients en 1f |
| F. `pointages.prenom/nom` | Instantané. | lot 2 |

## 4. Étapes

Un commit par étape, avec `./gradlew test` complet, seul sur la machine, avant chaque commit.

| Étape | Contenu |
|---|---|
| Phase 0 | Script d'inventaire, ce document, rattrapage de la base dev |
| B1 | Outils de migration communs : normalisation, rapport sans données personnelles, fichier de décisions, collection `rapprochements` |
| B2 | Référentiel site : `clientId`, `contratClientId`, `superviseurId`, `version` ; paramètres `terrain.site.clientObligatoire` et `contratObligatoire` ; désactivation au lieu de suppression ; `GET /api/referentiels/sites` ; ChangeUnit `0029-sites-referentiel` |
| B3 | Affectations RH par `siteId` ; migration `0030` (§3.2) ; périmètre par `siteId` |
| B4 | Fiches : téléphone normalisé, doublons internes rapportés sans fusion ; migration `0031` ; index `0113` |
| B5 | Legacy (§3.1) : migration `0032`, archivage `0033`, suppression du module `/api/employe-complet` |
| B6 | Rapprochement des comptes : migration `0034`, API `/api/parametres/rapprochements/comptes` |
| **Arrêt** | Rapport de chaque migration sur les jeux de test, et contrôles du prestataire |
| Correctif B6 | Décision sur un compte DIRECTION ou ADMIN réservée à DIRECTION, quelle que soit l'action (consigne du 10/12) |
| B6b | Panneau « Cas à trancher » du Personnel : `/api/gestion-personnel/rapprochements` (doublons sans fusion, fiches legacy, libellés de site), mêmes garde-fous (fiche reliée à un compte DIRECTION ou ADMIN : DIRECTION seule ; sa propre fiche : refus) |
| B7 | Projection d'identité, `/api/referentiels/employes`, règle `COORDONNEES`, fin de `DossierEmployeResumeDto` |
| B9 | Jeu e2e `9103` (`E2eReferentielsSeed`) : cas de rapprochement (matricule, e-mail, téléphone, sans fiche, contradictoires, multiples), doublons, legacy, deux sites avec GPS, deux agents affectés, alerte escaladée à la Directrice (rattachée à sa fiche par e-mail), compte RH ; migrations 0031, 0032, 0034 rejouées ; vérifié par `E2eSeedIT` |
| B10 | Annexe 1d de `basculement-v3.md` (avant : `inventaire-identites.js`, `rapport-a-blanc-1d.js` ; après : `controles-apres-1d.js` ; retour arrière valable avant toute saisie), `detecter-doublons.js` (téléphones des fiches non bloquants), clés de comptage sans point, `RapportABlanc1dScriptIT` (scripts et migrations d'accord sur un même jeu), contrat OpenAPI, `CLAUDE.md`, écarts dans la conception |
| F1 à F6 | Front : client généré, affectations par `siteId`, sélecteurs sur le référentiel, écran de rapprochement, site, parcours e2e |

## 5. Ce qui reste (complété au fil de la sous-branche)

- 1d-2 : convergence des copies (catégories B et C), formateur interne ; ses migrations commencent à `0035`.
- **Base dev, connexion de la Directrice** (§2.5) : le `.env` ne correspond pas au compte migré. Trois sorties possibles : vous vous connectez avec l'ancien mot de passe ; vous alignez `SUPERADMIN_EMAIL` du `.env` ; ou la base dev est remise à zéro, l'amorçage recréant alors le compte depuis le `.env`. **Décision du 10/12 : l'utilisateur s'en charge lui-même ; rien n'est modifié sur la base pour cela.**
- **Message aux utilisateurs avant le basculement** : à leur première connexion en V3, tous (Directrice comprise) se reconnectent avec leur mot de passe habituel puis en choisissent un nouveau (décision du 10/12, annexe 1g de `basculement-v3.md`).
- **Anciens comptes rattachés par e-mail seulement** : en production, les anciens comptes ne se rattachent que par e-mail. Avant le basculement, les RH vérifient l'e-mail des fiches du personnel de bureau pour réduire les cas à trancher (consigne du 10/12).
- **Téléphones en double** : à traiter avant la connexion des agents par téléphone (1m). L'index unique ne porte que des valeurs uniques ; une valeur en double est conservée dans `telephoneOrigine`.

## 6. Écarts avec la conception

1. `clientId` obligatoire seulement si le paramètre daté `terrain.site.clientObligatoire` est à `true` (`false` jusqu'à 1f). Accepté le 09/12.
2. Les instantanés gardent leurs noms de champs actuels, sans sous-objet `instantane`, jusqu'aux lots des modules. Accepté.
3. Les cas non tranchés vont dans la collection `rapprochements` (écran) en plus du fichier de décisions : le démarrage n'est pas refusé. Accepté, avec le contrôle du prestataire du §1.
4. Règle fixe `COORDONNEES` (§1). Acceptée avec ses quatre cas de visibilité.
5. Téléphone en double : retiré du champ indexé, conservé dans `telephoneOrigine`. Accepté.
6. Cas des fiches tranchés avec VALIDATION sur `rh.dossierEmploye`, cas des comptes avec VALIDATION sur `parametres.utilisateurs`. Accepté.
7. Les paramètres du site s'appellent `terrain.site.clientObligatoire` et `terrain.site.contratObligatoire`, et non `exploitation.site.*` : une clé commence obligatoirement par un module du catalogue (`CatalogueParametres.MODULES`), et l'Exploitation y est le module `terrain`. Comportement inchangé.
8. Numérotation des ChangeUnits décalée d'un rang par rapport au plan (la `0029` est prise par le référentiel site) : `0030` affectations, `0031` fiches, `0032` legacy, `0033` archivage legacy, `0034` comptes ; index `0113` ; e2e `9103`.
9. `/api/gestion-personnel/employes` reste ouverte en lecture aux autres modules (`DroitsExpr.REFERENTIEL`), mais ne leur renvoie plus que la projection d'identité `IdentiteEmployeDto` (coordonnées masquées) ; le plan la réservait à `rh.dossierEmploye`. Raison : une trentaine d'écrans l'appellent, dont ceux des sous-modules RH (congés, absences, heures sup.) ouverts à des comptes sans `rh.dossierEmploye`. Les sélecteurs de Stock, Terrain et Chimie passent sur `/api/referentiels/employes` (F3). `DossierEmployeResumeDto` est supprimé comme prévu.
10. Une affectation se désigne par son seul `siteId` (le libellé n'est plus exigé à l'écriture) : la validation de B3 l'exigeait encore, ce qui empêchait l'écran de n'envoyer que le site choisi dans la liste. Corrigé en B7.
11. Clés de comptage des rapports de migration sans point (consigne du 10/12) : `libelles.<source>` devient `libellesDecisionsFichier` / `libellesDecisionsEcran` / `libellesRegleSure` (0030), `fichesEnDoublon.<motif>` devient `fichesEnDoublonTelephoneEnDouble`, etc. (0031, `RapportMigration.Contenu.cle`). `RapportMigration.Contenu` refuse désormais toute clé avec un point ou commençant par `$` (`RapportMigrationContenuTest`).
12. Le rapport à blanc est complété par un script de contrôles après migration (`ops/mongo/controles-apres-1d.js`), et `detecter-doublons.js` marque les doublons de `dossiers_employes.telephone_unique` comme non bloquants (la `0031` les résout avant la création de l'index). Sans cela, l'étape 2 du basculement aurait arrêté le prestataire sur un cas que la migration traite. Les deux scripts et le rapport à blanc sont vérifiés contre les migrations sur un même jeu (`RapportABlanc1dScriptIT`).

## 7. Migrations

| ChangeUnit | Transaction | Effet |
|---|---|---|
| `0008` (modifiée) | — | réparation `runAlways` de `siteAffecte` neutralisée : le libellé est désormais dérivé des `siteId` à l'écriture |
| `0029-sites-referentiel` | oui | `version` et champs du référentiel sur `sites_clients` ; paramètres `terrain.site.clientObligatoire` / `contratObligatoire` à `false` |
| `0030-sites-affectations` | oui | libellé d'affectation → `siteId` (code puis nom normalisés, fichier de décisions, décisions prises à l'écran) ; `SITE_INCONNU`, `SITE_AMBIGU`, `SITE_NON_LOCAL` en attente |
| `0031-dossiers-normalisation` | oui | téléphone E.164, `telephoneOrigine`, `version` ; doublons rapportés et rangés dans `rapprochements`, sans fusion |
| `0032-employes-legacy` | oui | `employes_complet` / `employes` rapprochés par agentId puis matricule avec contrôle du nom ; lien = champs vides complétés et `idsHistoriques` ; `RAPPROCHEMENT_FAIBLE`, `ORPHELIN`, `AGENTID_NOM_DIVERGENT`, `CONFLIT_CHAMP` en attente |
| `0033-archivage-employes-legacy` | non (comme `0026`) | `archive_employes_complet`, `archive_employes` |
| `0034-comptes-rapprochement` | oui | comptes `aRelier` rattachés par matricule, e-mail, téléphone ; `AUCUNE_FICHE`, `FICHES_MULTIPLES`, `FICHE_DEJA_LIEE`, `CRITERES_CONTRADICTOIRES` en attente |
| `0113-index-referentiels` | non | `telephone_unique` (filtre partiel), `affectations.siteId`, `idsHistoriques`, `sites_clients.clientId` |
| `9103-e2e-referentiels` | — | profil `e2e` seulement (§4, B9) |

Toutes rejouables sans effet, avec un rapport dans `migration_rapports` (comptages par motif, identifiants seulement, aucune donnée personnelle en clair). Les fichiers de décisions `src/main/resources/migrations/decisions/<migration>.csv` sont relus à chaque exécution. Procédure du prestataire, contrôles et retour arrière : annexe 1d de `docs/exploitation/basculement-v3.md`.

## 8. Tests

Nouveaux tests de 1d :

| Test | Vérifie |
|---|---|
| `NormalisationTest`, `DecisionsMigrationTest`, `RapportMigrationContenuTest` | normalisation (texte, e-mail, téléphone E.164) ; lecture du fichier de décisions ; clés de comptage sans point |
| `RapprochementsEnAttenteIT` | collection `rapprochements` : ouverture, rejeu sans doublon, décision |
| `SitesReferentielMigrationIT`, `ReferentielSiteIT` | `0029` ; site sélectionnable par RH, Stock et Terrain ; client et contrat obligatoires quand les paramètres sont à `true` ; désactivation |
| `MigrationSitesAffectationsIT` | `0030` : rapprochement par libellé, cas ambigus et inconnus, effectif par site identique avant et après, rejeu |
| `DoublonsDossiersIT` | `0031` : doublons rapportés, aucune fusion, téléphone en double retiré du champ indexé |
| `MigrationEmployesLegacyIT` | `0032`, `0033` : cas univoques, ambigus, orphelins, conflits ; décisions CSV puis 0 cas non résolu ; rejeu |
| `RapprochementComptesIT`, `RapprochementSecuriteIT` | `0034` : ordre des critères, contradiction, fiche déjà liée, rejeu ; API (401 / 403 / accès, VALIDATION, réservé à DIRECTION) |
| `RapprochementFichesIT` | « Cas à trancher » : doublon, legacy, libellé de site ; garde-fous DIRECTION et « pas pour soi » |
| `ReferentielEmployeIT` | lecture par Stock, Terrain et Chimie ; périmètre ; `COORDONNEES` visibles dans les quatre cas, masquées pour un compte Terrain hors périmètre et pour un compte Stock |
| `RapportABlanc1dScriptIT` | rapport à blanc, contrôles après migration et `detecter-doublons.js` d'accord avec les migrations sur un même jeu |

Tests existants mis à jour : `IndexesAttendusIT`, `DetecterDoublonsScriptTest`, `RoutesPubliquesIT` (`/api/employe-complet` supprimée), `RoutesSuppressionIT` et `SuppressionsInterditesArchTest` (entrées « 1d » retirées), `MigrationDroitsIT` (mot de passe à changer pour tous), `E2eSeedIT`, `PerimetreEtSortieIT` (périmètre par `affectations.siteId`).

## 9. Contrats d'API modifiés

- **Nouvelles routes** : `GET /api/referentiels/employes` (+ `/{id}`), `GET /api/referentiels/sites` (+ `/{id}`), `/api/parametres/rapprochements/comptes` (`GET`, `/{id}`, `POST /{id}/decider`), `/api/gestion-personnel/rapprochements` (idem), `POST /api/terrain/sites-clients/{id}/desactiver {motif}` et `/reactiver`. `operationId` explicites (noms stables dans le client généré du front).
- **Supprimées** : `/api/employe-complet/**`, `DELETE /api/terrain/sites-clients/{id}`.
- **Modifiées** : `AffectationSite` porte `siteId` (fait foi) et `siteLibelleOrigine` (lecture seule) ; `siteAffecte` est calculé par le serveur. `GET /api/gestion-personnel/employes/**` renvoie `IdentiteEmployeDto` à un compte sans `rh.dossierEmploye` (à la place de `DossierEmployeResumeDto`, supprimé). Téléphone et e-mail peuvent être `null` avec `_masques`.

## 10. Commits et suite complète (backend)

`6a1acba` (phase 0), `baaba6c` (B1), `8e592f2` (B2), `f21f6da` (B3), `3bc14fa` (B4), `750c743` (correctif `0025`), `a4e3644` (B5), `22fe726` (B6), `b8eb446` (correctif B6), `ead91d8` (B6b), `abec89f` (B7), `fbd2364` (B9), `8af5fda` (B10), `8c19402` (`operationId` explicites, schémas OpenAPI distincts, fiche e2e complète), puis ce compte rendu.

Suite complète sur `8c19402` : **1 213 tests, 0 échec, 0 ignoré** (13 min, seule sur la machine). Référence de 1g : 1 174.

## 11. Phase F : écrans (front)

### 11.1 Étapes

| Étape | Contenu |
|---|---|
| F1 | Tags `referentiels` et `rapprochements` dans `ng-openapi-gen.json`, client régénéré (`ReferentielsService`, `RapprochementsService`) ; libellé `RAPPROCHEMENT_COMPTE` au journal des accès |
| F2 | Fiche employé : le site d'une affectation se choisit dans `/api/referentiels/sites` et s'enregistre par `siteId` ; une ancienne ligne sans `siteId` garde son libellé avec un avertissement ; contrôle de capacité et chevauchement des créneaux par `siteId` |
| F3 | `selecteur-employe` (Stock), `selecteur-agent` (Terrain), opérateur d'OF (Chimie) sur `/api/referentiels/employes` (`IdentiteEmployeDto`) ; `formulaire-affectation` recharge la fiche complète après le choix |
| F4 | Paramètres et accès › **Rapprochement des comptes** (à traiter / traités, motif, LIER à une fiche candidate ou sans compte, EXTERNE avec date de fin, TECHNIQUE, motif obligatoire) ; Personnel › **Cas à trancher** (doublons, legacy, libellés de site ; recherche d'une fiche). Bouton de décision seulement avec VALIDATION ; refus du serveur affichés tels quels. Routes, garde et menu |
| F5 | Sites : désactivation motivée (10 caractères minimum) et réactivation au lieu de la suppression ; fiche et liste du Personnel : téléphone et e-mail sous `app-champ-masque` |
| F6 | Parcours e2e (§11.3), `docs/tests/e2e.md`, `CLAUDE.md` du front |

### 11.2 Corrections faites pendant la phase F

- **Noms du client généré** : springdoc numérotait les opérations homonymes (`lister_3`…) et deux records `Decision` se confondaient en un seul schéma. `operationId` explicites et records renommés (`8c19402`).
- **Liste des sites de la fiche** : quand le référentiel arrivait après la fiche, la liste se reconstruisait et affichait « — Sélectionner — » alors que le contrôle portait bien le site (course relevée par l'e2e `affectation-site`). Options suivies par identifiant (`trackBy`).
- **Lint strict des fichiers touchés** : 78 problèmes anciens corrigés dans 14 fichiers (61 étiquettes reliées à leur champ, dont des identifiants indexés pour les lignes d'affectation et un par instance du sélecteur d'agent ; `any` typés ; méthodes vides ; zone de dépôt du contrat accessible au clavier).
- **Jeu e2e** : la date d'embauche se range sous le champ Mongo historique `dateEntree` ; l'agent 1 reçoit une identité complète pour que l'assistant de la fiche puisse être traversé.

### 11.3 Parcours e2e

| Fichier | Vérifie |
|---|---|
| `rapprochement.spec.ts` | la Directrice passe `sans.fiche@` en accès externe (date de fin exigée), le retrouve dans « Traités » ; relie `m.sow@` à l'une des fiches candidates ; la RH rend un doublon « même téléphone » à une fiche, sans fusion ; deux anciennes fiches legacy en attente |
| `affectation-site.spec.ts` | la liste des sites de la fiche montre le site du référentiel ; changement de site enregistré, `siteId`, nom et `siteAffecte` recalculés par le serveur |
| `referentiel-employe.spec.ts` | le compte Stock cherche un employé dans un bon : téléphone et e-mail à `null` avec `_masques` ; la RH voit les coordonnées sur la fiche |
| `alerte-escaladee.spec.ts` | la Directrice traite l'alerte escaladée jusqu'à elle, avec un commentaire (dette de 1g, CDC §6.4) |

### 11.4 Écarts avec le plan

- **Participants des formations** : laissés sur `/api/gestion-personnel/employes`, qui charge jusqu'à 500 fiches ; le référentiel plafonne à 200 par page. À reprendre avec le formateur interne en 1d-2.
- **Tag `sites-clients`** : non ajouté au client généré ; le service écrit à la main (`TerrainSiteClientService`) reçoit `desactiver` / `reactiver`. Les écrans du Terrain passeront au client généré dans leur lot.
- **`clientId` du site** : aucun champ à l'écran tant que `terrain.site.clientObligatoire` est à `false` (le module Clients arrive en 1f).

### 11.5 Contrats d'API

Ceux du §9 ; aucun autre changement pendant la phase F, hors les `operationId` (sans effet sur les chemins ni les corps).

### 11.6 Mesures

| Mesure | Résultat (11/12/2026) |
|---|---|
| `npm run e2e` (front, backend profil e2e) | **35 parcours verts, 3 fois de suite** (28 de 1g + 7 nouveaux dans 4 fichiers ; 432 s, 275 s, 293 s serveurs compris) |
| `npm run test:ci` (Jest) | **47 suites, 409 tests, 0 échec** (400 en 1g ; specs des deux écrans de décision) |
| `ng build` | vert |
| `npm run lint:modifies` | vert (70 fichiers touchés depuis `refonte/v3`, client généré exclu) |
| `npm run api:generate` | sans différence avec le client commité |
| `./gradlew test` (backend, sur `8c19402`) | **1 213 tests, 0 échec, 0 ignoré** |

**Commits de la phase F (front)** : `01cfea7` (F1), `ac2cd16` (F2), `b7fdd71` (F3), `e1ac218` (F4), `84e67f2` (F5), `24dff7d` (F6). Backend : `8c19402`, puis ce compte rendu. **Rien n'est fusionné ni poussé.**

### 11.8 Vérification du 11/12 : plafond de 200 fiches du référentiel

`GET /api/referentiels/employes` renvoie 200 fiches au plus par page. Chaque écran qui l'appelle a été vérifié :

| Écran | Avant | Résultat |
|---|---|---|
| `selecteur-employe` (bons de Stock) | recherche côté serveur à la frappe (`q`, 2 caractères minimum, 20 résultats) | conforme |
| `selecteur-agent` (Terrain, affectations RH, alertes, interventions, phytosanitaire…) | recherche côté serveur à la frappe (`q`, filtres département et statut, 20 résultats) | conforme |
| « Cas à trancher » (recherche d'une fiche cible) | recherche côté serveur (`q`, 20 résultats) | conforme |
| **Ordre de fabrication (Production Chimie)**, opérateur responsable | **une seule page de 200 fiches actives**, puis choix dans une liste déroulante : au-delà de 200 employés actifs, un opérateur était introuvable | **corrigé** : `app-selecteur-agent` (recherche côté serveur à la frappe, tous départements, personnel actif) ; le nom de l'opérateur vient de la fiche choisie |

Aucun autre écran n'appelle le référentiel. Le suivi des participants aux formations lit `/api/gestion-personnel/employes` (500 fiches), et non le référentiel ; il est à reprendre en 1d-2 (§11.4).

Tests :
- backend, `ReferentielEmployeIT.au_dela_de_200_fiches_la_250e_est_retrouvee_par_la_recherche` : 260 fiches créées ; une page demandée à 1 000 renvoie 200 fiches sans la 250e ; la recherche la retrouve par son matricule (`RE-V250`, 1 résultat) et par son nom. 4 tests sur 4 verts ;
- front, `formulaire-ordre.component.spec.ts` (nouvelle) : aucune page chargée à l'ouverture ; la frappe appelle le serveur avec `q`, `statut: ACTIF`, sans département ; l'OF est enregistré avec la 250e fiche et son nom. 3 tests sur 3 verts. `ng build` et `npm run lint:modifies` verts.

### 11.7 Écrans à retester (recette)

Fiche employé (création et modification : choix du site, ancien libellé, capacité d'un site) ; sélecteurs d'employé des bons, d'agent du Terrain, d'opérateur d'OF ; Paramètres et accès › Rapprochement des comptes ; Personnel › Cas à trancher ; liste des sites (désactiver, réactiver) ; fiche et liste du Personnel avec un compte sans droit RH (coordonnées masquées) ; tableau des alertes Terrain avec la Directrice.

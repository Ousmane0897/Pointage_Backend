# Correctifs e2e de 1d-2 (`refonte/v3-correctifs-e2e-1d2`)

Sous-branche ouverte le 15/12/2026 depuis `refonte/v3` (backend `b3e13ab`, front `edfd5bf`), dans les deux dépôts. Plan accepté le 15/12, avec l'option (b) pour les grilles d'évaluation : gestion complète au lieu d'une lecture seule. Nouveaux commits uniquement : aucun `amend`, aucun `rebase`. Poussée le 16/12, avec la fusion de 1e dans `refonte/v3` (§6.1).

### Résumé en 10 lignes

1. Au premier passage e2e de 1e (15/12), 4 parcours de 1d-2, déjà fusionnés dans `refonte/v3`, échouent. Ce ne sont pas des régressions de 1e : 1e ne touche à aucun des fichiers en cause.
2. Ces 4 échecs se produisent à chaque passage sur le code de 1d-2. Les « 3 passages verts » annoncés le 14/12 ne les ont donc pas exécutés (§3).
3. Besoin de formation : le parcours attendait `/besoins-formation`, alors que la route est `/formations/besoins`. C'est un défaut du parcours, corrigé.
4. Supérieur choisi par recherche : la fiche `E2E-A02` du jeu `9103` était incomplète (CNI, naissance, genre…), et l'assistant bloquait « Suivant ». Le jeu est complété.
5. Contrôle chimie : aucune grille de contrôle pour « Détergent essai » dans le jeu `9104`, et l'écran n'affichait pas le formulaire. Le jeu est complété.
6. Évaluation : `GET /api/developpement-rh/evaluations/grilles` répondait **404**. Aucune route ne servait les grilles d'évaluation, ni en V3 ni sur `main` : l'écran est donc cassé en production.
7. Grilles d'évaluation : service et routes complets. Liste paginée avec `q`, lecture, création, modification sous `@Version`, désactivation motivée et réactivation, sans DELETE. Droits sur `rh.evaluations`.
8. Une grille désactivée reste lisible par les évaluations qui l'utilisent, mais ne sert plus à en créer une (400). La ChangeUnit `0048` pose `version: 0` sur les grilles existantes.
9. Front : la liste remplace « Supprimer » par « Désactiver » (motif d'au moins 10 caractères) et « Réactiver ». Le formulaire renvoie la version lue. Un nouveau parcours e2e `grilles-evaluation.spec.ts` est ajouté.
10. Nouvelle règle de vérification e2e : annoncer le total attendu et la liste des fichiers. Un passage ne compte que si son résumé atteint ce total (§4).

## 1. Diagnostic des 4 échecs (traces Playwright du 15/12)

| Parcours | Ce que montre la trace | Nature | Correction |
|---|---|---|---|
| `convergence-identites.spec.ts:67` (besoin) | `POST /api/developpement-rh/formations/besoins` → 201, mais le parcours attend une réponse sur `/besoins-formation` et s'arrête au bout de 60 s | défaut du parcours (la route serveur est la même depuis `b8d1e0e`, le 12/08) | adresse attendue corrigée (front) |
| `convergence-identites.spec.ts:81` (évaluation) | `GET /api/developpement-rh/evaluations/grilles` → **404** : la liste des grilles est vide, le parcours ne trouve pas `e2e-grille-evaluation` | route serveur absente (écran cassé en production aussi) | grilles d'évaluation servies (§2) |
| `convergence-identites.spec.ts:150` (supérieur) | l'assistant de la fiche refuse « Suivant » à la première étape : CNI, date de naissance, genre, nationalité et situation matrimoniale manquent sur `E2E-A02` | jeu de données incomplet (`9103`, depuis 1d) | fiche `E2E-A02` complétée comme `E2E-A01` |
| `convergence-qualite-materiel.spec.ts:18` (contrôle chimie) | `GET …/controle-qualite/grilles/pour-lot/e2e-lot-a-controler` → **204** : aucune grille, pas de formulaire | jeu de données incomplet (`9104`) | grille de contrôle « Détergent essai » ajoutée (un test pH non obligatoire) |

Pour vérifier que 1e n'est pas en cause, les fichiers ont été comparés entre `refonte/v3` et `refonte/v3-1e-articles`, sans aucune différence : services front des besoins et des évaluations, deux fichiers de parcours, écrans du Personnel et du contrôle chimie, jeux `9103`/`9104`, `GrilleControleService`, contrôleurs RH, `DossierEmployeService`.

## 2. Grilles d'évaluation RH

| Route | Droit | Effet |
|---|---|---|
| `GET /api/developpement-rh/evaluations/grilles?q=&actif=&page=&size=` | LECTURE `rh.evaluations` | `PageResponse` triée par titre ; `q` cherche dans le titre et la description (insensible à la casse, motif échappé) ; `size` borné à 200 |
| `GET /grilles/{id}` | LECTURE | 404 si inconnue |
| `POST /grilles` | SAISIE | 201 ; grille active, `version` 0, date de création du jour |
| `PUT /grilles/{id}` | SAISIE | titre, description, périmètre, critères ; l'état et la date de création ne changent pas ; `version` envoyée différente → **409 `CONFLIT_VERSION`** |
| `POST /grilles/{id}/desactiver {motif}` | **VALIDATION** | motif d'au moins 10 caractères (400 sinon), auteur et date enregistrés ; déjà désactivée → **409 `TRANSITION_INTERDITE`** |
| `POST /grilles/{id}/reactiver` | **VALIDATION** | motif, auteur et date effacés ; déjà active → 409 |

- **Règles d'une grille** : ce sont celles du formulaire, désormais contrôlées aussi par le serveur (400 avec le message). Titre obligatoire, au moins un critère, chaque critère avec un code (unique dans la grille) et un libellé, poids de 1 à 100, somme des poids égale à 100.
- **Nouvelle évaluation sur une grille désactivée** : refusée en 400. Une évaluation existante continue de lire sa grille.
- **ChangeUnit `0048-grilles-evaluation-version`** : elle pose `version: 0` sur les grilles qui n'en ont pas (ajout seul, rejouable, rapport seulement s'il y a eu des grilles à versionner). Sans elle, Spring Data prendrait une grille existante pour une nouvelle, et son premier enregistrement échouerait. Ordre `0048`, après la `0047` de 1e, donc sans collision à la fusion. Annexe de `basculement-v3.md` complétée.
- **Front** :
  - la liste remplace « Supprimer » (DELETE, qui aurait donné 404 puis 403 `RoutesSuppressionIT`) par « Désactiver ». Ce bouton ouvre un panneau de motif sous la ligne ; « Désactiver » reste grisé sous 10 caractères, et le message du serveur s'affiche en cas de refus. « Réactiver » apparaît sur une grille désactivée, et le motif s'affiche sous le statut. Ces deux actions passent par le client généré (`desactiverGrilleEvaluation`, `reactiverGrilleEvaluation`) ;
  - le formulaire renvoie la version lue et n'envoie plus l'état (la case « Grille active » est retirée). Il affiche le message du serveur : règle refusée, ou conflit de version ;
  - `supprimerGrille` est retiré d'`EvaluationService`.
- **Écarts, une ligne chacun** :
  - la case « Grille active » disparaît du formulaire, l'état ne change plus que par désactivation ou réactivation (droit VALIDATION au lieu de SAISIE). Visible : oui ;
  - la grille désactivée reste dans la liste, avec son motif. Visible : oui.

## 3. Pourquoi ces 4 parcours ont été annoncés verts en 1d-2

**Constat** : sur le code fusionné de 1d-2 (front `edfd5bf`, backend `b3e13ab`), ces 4 parcours échouent à chaque passage. Le serveur ne sert pas les grilles. La route du besoin n'a pas changé depuis le 12/08. Le jeu `9103` n'a jamais complété `E2E-A02`. Aucun jeu ne crée de grille de contrôle chimie. Un passage complet de 44 parcours ne pouvait donc pas être vert.

**Chronologie du 14/12** (heures UTC des commits et des messages) :

| Heure | Événement |
|---|---|
| 12:40 | `83b6ca9` (F6) : parcours `convergence-identites.spec.ts`, avec les tests du besoin, de l'évaluation et du supérieur |
| 14:49 | `31bf087` (F7, sanctions) |
| 14:53 | parcours `convergence-qualite-materiel.spec.ts` écrits (pas encore commités) ; le jeu `9104` gagne le compte qualité, sans grille de contrôle chimie |
| 15:06 | `9cd30f9` (backend : compte qualité du jeu `9104`) |
| 15:11:34 | `7831834` (F8 : commit du parcours qualité et matériel) |
| 15:11:53 | mon message « e2e à lancer : `npm run e2e` trois fois de suite, 44 parcours en tout, dont 9 pour 1d-2 » |
| 15:15:14 | message « e2e 3 fois verts, tu peux pousser » |
| 15:15:26 | `4bb22bb` : j'écris « 44 parcours, verts 3 fois de suite » dans le compte rendu, puis je pousse |

**Explication** :
- Le message « 3 fois verts » arrive **3 min 21 s** après ma demande « e2e à lancer » de 15:11:53. Un passage de 44 parcours dure environ 7 à 9 minutes (56 parcours : 9,2 min le 15/12). Les passages évoqués ne peuvent donc pas être 3 passages complets lancés après le dernier état du code. Ils sont antérieurs, ou partiels (un fichier, un filtre), ou leur résumé n'a pas été comparé au total.
- Quel que soit le passage, les tests du besoin, de l'évaluation et du supérieur échouent sur ce code dès qu'ils sont exécutés. Les passages évoqués n'ont donc pas exécuté ces parcours, ou leur résumé comptait des échecs.
- **La faute de méthode est la mienne, dans le compte rendu** : j'ai écrit « 44 parcours, verts 3 fois de suite ». J'avais pris le nombre 44 dans la liste des parcours (`playwright test --list`), pas dans un résumé de passage. J'avais annoncé ce total, mais je n'ai pas demandé le résumé des passages, et je n'ai pas relevé que la réponse arrivait trop tôt pour trois passages complets. Je ne peux pas reconstituer ce qui a été lancé réellement. Je sais seulement qu'aucun résumé « 44 réussis » n'a été transmis.
- La règle du §4 empêche que cela se reproduise : un « vert » sans résumé au total attendu ne compte pas.

## 4. Règle de vérification e2e (consigne du 15/12)

Avant chaque « e2e à lancer », annoncer **le nombre total de parcours attendus et la liste des fichiers** (sortie de `npx playwright test --list`). Un passage ne compte que si **son résumé atteint ce total** (« N passed », N = total annoncé, aucun échec, aucun parcours ignoré). Un passage plus court (filtre, fichier seul, arrêt en cours) ne compte pas. Règle écrite dans `docs/tests/e2e.md` (front) et dans les deux `CLAUDE.md`.

## 5. Mesures

| Mesure | Résultat |
|---|---|
| `GrillesEvaluationIT` (nouveau, chaîne de sécurité réelle) | 7/0 : droits LECTURE/SAISIE/VALIDATION, liste et recherche, règles, verrou optimiste, désactivation et réactivation, refus d'une grille désactivée pour une nouvelle évaluation, migration `0048` rejouable |
| Tests ciblés | `E2eSeedIT` 4/0 (fiche `E2E-A02` complète, grille chimie, grille versionnée), `RoutesSuppressionIT` 1/0, `NiveauxExplicitesArchTest` 1/0, `SuppressionsInterditesArchTest` 2/0, `ContratOpenApiExportIT` 1/0, `EvaluationPeriodique*` 9/0 |
| `./gradlew test` (suite complète) | non lancée sur cette sous-branche seule : vérifiée à travers 1e (décision du 16/12, §6), **1 287 tests, 0 échec, 0 ignoré** sur `refonte/v3-1e-articles` |
| `npm run test:ci` (Jest) | 58 suites, 440 tests, 0 échec (dont 7 nouveaux : liste et formulaire des grilles) |
| `ng build`, `npm run lint:modifies` | verts |
| `npm run e2e` | non lancé sur `refonte/v3` seule (45 parcours) : vérifié à travers 1e (décision du 16/12, §6), **3 passages d'affilée, 57 passed chacun** (57 parcours dans 27 fichiers, dont les 45 de cette sous-branche) |

## 6. Suite du 16/12 : « supérieur choisi par recherche » encore rouge

Passage complet du 16/12 sur `refonte/v3-1e-articles` (suite backend verte) : échec de `convergence-identites.spec.ts:150` (délai de 60 s dans `waitForResponse`, aucun PUT), la boucle s'arrêtant à ce passage. Trois causes, toutes dans le jeu ou le parcours, corrigées sur `refonte/v3-1e-articles` :

| Cause | Preuve | Correctif |
|---|---|---|
| Fiche `E2E-A02` sans e-mail : l'assistant exige l'e-mail à l'étape 3 « Contacts » (le serveur, non) ; le parcours restait bloqué sur « Veuillez remplir tous les champs obligatoires des contacts. » et le PUT ne partait jamais. Le correctif du 15/12 avait complété l'identité (étape 1), pas les contacts. | capture et instantané de page : « Étape 3 sur 5 — Contacts », « L'e-mail est obligatoire. » | e-mail ajouté dans `9103` ; `E2eSeedIT` vérifie aussi téléphone, e-mail, agentId ; le parcours contrôle « Étape n sur 5 » après chaque « Suivant » (échec immédiat, avec l'étape, au lieu de 60 s). |
| Corps du PUT lu par `postDataBuffer()` : l'envoi est multipart et la partie JSON `dossier` est un Blob, que Chromium ne transmet pas à Playwright ; le parcours lisait `{}`. | trace : `postData` absent sur le PUT (200) | outil `capturerPartiesMultipart` / `partieMultipart` (`e2e/outils/outils.ts`) : la page note le texte des parties Blob au `FormData.append`. Même défaut, **silencieux**, dans le contrôle chimie de `convergence-qualite-materiel.spec.ts` (ses `not.toContain` portaient sur un corps vide et passaient toujours) : corrigé de la même façon, avec un contrôle positif (`lotId`). |
| Course dans `choisirFiche` quand la fiche a déjà un supérieur (dès la 2ᵉ répétition) : le sélecteur réécrit le nom déjà choisi quand sa lecture par id revient ; arrivée après l'effacement, la saisie s'ajoutait derrière (« Ndeye SarrNdeye »). L'attente de réponse reconnaissait aussi cette lecture par id. | instantané de la répétition 2 | l'outil attend la recherche (`?q=`), vérifie la valeur du champ et recommence sinon (`toPass`). |

Écran : pas d'utilisateur bloqué par ces défauts de parcours. Écart relevé : l'assistant et l'import Excel exigeaient un e-mail que le serveur n'exige pas ; une fiche sans e-mail (fiches anciennes, agents de terrain sans adresse) ne se modifiait à l'écran qu'en lui inventant une adresse. **Règle tranchée le 16/12** : e-mail facultatif partout (format contrôlé s'il est rempli), obligatoire seulement pour un compte INTERNE ; corrigé en 1e (`1e-articles.md` §4, écart 12, et §11).

Vérifications (base remise à zéro à chaque lancement) : `E2eSeedIT` 4/0 ; `convergence-identites.spec.ts` + `convergence-qualite-materiel.spec.ts` : **9 passed** ; parcours du supérieur `--repeat-each=5` : **5 passed**. Le fichier entier en `--repeat-each=5` n'a pas de sens sur une seule base : plusieurs parcours consomment leur donnée (bulletin validé, évaluation créée pour la période) dès la 1ʳᵉ répétition.

### 6.1 Résultat final (16/12)

Décision du 16/12 : pas de report des correctifs du §6 sur `refonte/v3` par cette sous-branche ; la fusion de 1e dans `refonte/v3` les y apporte, et seule `refonte/v3-1e-articles` est vérifiée.

| Mesure, sur `refonte/v3-1e-articles` | Résumé réel |
|---|---|
| `./gradlew test` (lancée par l'utilisateur) | 1 287 tests, 0 échec, 0 erreur, 0 ignoré (203 classes) |
| `npm run e2e`, 3 passages d'affilée (lancés par l'utilisateur) | « 57 passed » ×3, sans échec, parcours ignoré ni instable (total annoncé : 57 parcours dans 27 fichiers) |

Les 4 parcours de 1d-2 du §1 (besoin de formation, supérieur choisi par recherche, contrôle chimie, évaluation) passent dans ces trois passages. Fusion `--no-ff` de 1e dans `refonte/v3` et push de `refonte/v3`, `refonte/v3-1e-articles` et `refonte/v3-correctifs-e2e-1d2` décidés le 16/12.

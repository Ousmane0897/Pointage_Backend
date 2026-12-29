# Lot 1 / 1k — Notifications persistées, interface SMS, double authentification

Branche `refonte/v3-1k-notifications-sms` (backend et front), créée le 28/12/2026 depuis `refonte/v3` (back `76c44fb`, front `13d9db0`). Elle porte D14 (notifications), D11 (interface SMS et faux fournisseur) et D9 (double authentification par SMS) de `lot-1-conception.md`, ligne F008. Plan validé le 28/12 : écarts 1 à 6 acceptés, avec trois corrections.

> **Point d'arrêt : fin du backend (B0 à B9).** Les écrans (F1 à F6) attendent votre accord. Rien n'est fusionné ni poussé.

### Résumé en 10 lignes

1. **SMS** : interface `FournisseurSms`, avec un faux fournisseur (`factice`, en mémoire, par défaut hors prod) et `aucun` (par défaut en prod). `factice` en prod refuse le démarrage. `ServiceSms` applique les limites et tient le journal `sms_envoyes`, **sans le texte des messages**.
2. **Double authentification** : exigée si trois conditions sont réunies :
   - la propriété est vraie ;
   - un profil actif du compte l'exige ;
   - un fournisseur est disponible.

   Après le mot de passe, la connexion renvoie un 202 avec un défi opaque. Un code de 6 chiffres haché part par SMS **en direct**, jamais par l'outbox. Les jetons ne sont émis qu'après le bon code. 3 codes faux mènent au verrouillage (423) ; un compte sans numéro reçoit un 403 `TELEPHONE_REQUIS`.
3. **La Directrice n'est jamais bloquée tant qu'aucun fournisseur réel n'est branché** : en prod sans fournisseur, elle se connecte par mot de passe. Le démarrage écrit un WARN et chaque connexion concernée est journalisée.
4. **Numéro du second facteur propre au compte** :
   - le titulaire le change avec son mot de passe et un code envoyé au nouveau numéro ;
   - pour un autre compte, seul un compte DIRECTION le change, avec un motif ;
   - tout changement est journalisé, numéros masqués ;
   - le champ est masqué (`COORDONNEES`) pour qui n'a pas le droit.
5. **État de la sécurité** (`GET /api/parametres/securite/etat`) : fournisseur, double authentification demandée et effective, comptes sans numéro, comptes DIRECTION actifs avec numéro, conditions de branchement (correction 2).
6. **Notifications persistées** (`notifications`) : produites seulement par des consommateurs d'événements (règle vérifiée par ArchUnit). Chaque canal (APP, EMAIL, SMS) a son événement, donc son propre nouvel essai. Les canaux de chaque type sont un paramètre daté. Routes `/api/moi/notifications`.
7. **Principal STOMP = identifiant du compte** : les notifications ciblées arrivent enfin, y compris Terrain. Les congés résolvent l'e-mail en compte jusqu'à 1h.
8. **Bons de stock** : soumission, validation, refus, reprise et annulation deviennent des notifications. **Le mail de création est le canal EMAIL de `BON_CREE`** : il est réessayé en cas de panne SMTP, sans renvoi aux autres destinataires.
9. **Alertes Terrain** : création, escalade et résolution publient un événement dans la transaction de l'alerte. Le destinataire reçoit sa notification et la diffusion `/topic/alertes-terrain` reste.
10. **Exploitation** :
    - index `0117` ;
    - `.env.example` ;
    - annexe 1k pour le prestataire : WARN attendu, contrôle, conditions de branchement, procédure d'urgence sans écriture en base.

    Correctif mémoire des tests (cache des contextes borné, planification coupée en test) : suite passée de 42 min 52 s (OOM) à 20 min.

## 0. Décisions prises pendant la sous-branche

| Date | Décision |
|---|---|
| 28/12 (questions du plan) | Faux fournisseur refusé en prod, sans dérogation. Code du second facteur envoyé au numéro propre au compte. Compte qui exige le second facteur sans numéro : refusé (403), avec une procédure préalable pour l'éviter. Notifications des congés reportées à 1h. |
| 28/12 (plan accepté) | Écarts 1 à 6 acceptés. Correction 1 : annexe vérifiée contre `docker-compose.yml` (service `springboot`, conteneur `springboot-backend`). Correction 2 : comptes DIRECTION avec numéro à l'état de sécurité ; condition « au moins 2 » avant le branchement ; procédure d'urgence (`UrgenceDoubleAuthentificationIT`). Correction 3 : délégué DIRECTION à désigner (Annexe B, point 8). |
| 28/12 (suite complète en OOM) | Pas d'augmentation du tas en premier recours : cache des contextes de test borné à 10, tâches planifiées coupées par `planification.active=false` dans la configuration de test. Le tas reste à 512 Mo. |

## 1. Backend : ce qui a été fait (B0 à B9)

| Étape | Commit | Contenu |
|---|---|---|
| B1 à B4 | `1d06426` (suite 1 416 / 0, 20 min) | **B1** : `services/sms` (`FournisseurSms`, `FournisseurSmsFactice` avec tampon de 200 messages, `FournisseurSmsAucun`, `ServiceSms` avec limites et journal `sms_envoyes` TTL 30 jours, `EtatSms` qui écrit le WARN au démarrage) ; `SecretsRequisVerificateur` refuse `factice` en prod et une valeur inconnue. **B2** : `GET /api/developpement/sms` (`@Profile("!prod")`, `parametres.journaux`). **B3** : `DeuxiemeFacteur` (code `SecureRandom` haché BCrypt, défi de 256 bits stocké en sha256, renvoi, limites), réglages datés `securite.deuxiemeFacteur.*`. **B4** : `LoginController` (202, `/deuxieme-facteur`, `/renvoyer`, publiques et limitées par `LimiteurDeuxiemeFacteur`), `PolitiqueDoubleAuthentification` (trois conditions), journal des accès `DEUXIEME_FACTEUR_*` et `TELEPHONE_REQUIS`. **Correctif mémoire** : `PlanificationConfig`, cache des contextes borné à 10, `planification.active=false` en test (voir `outillage.md` §2.6). |
| B5 | (ce commit) | `TelephoneSecuriteService` : `GET/POST /api/moi/telephone-securite`, `/verifier`, `POST /api/parametres/comptes/{id}/telephone-securite {telephone, motif}`. Normalisation `+221`, 409 `TELEPHONE_DEJA_UTILISE`. Mot de passe faux compté dans le verrouillage. Les étapes de connexion en cours sont invalidées à chaque changement. Journal d'audit et journal des accès, numéros masqués. `CompteDto` gagne `telephoneSecurite` (`@Sensible(COORDONNEES)`), `telephoneSecuriteRenseigne` et `doubleAuthentification`. `Compte.doubleAuthentification` est recalculé quand un profil est modifié, désactivé ou réactivé, dans la même transaction. `Droits.effectifs()` mémorisé par requête : sans cela, le masquage du numéro relisait les droits pour chaque compte d'une liste. Les refus de `DeuxiemeFacteur` sont traduits par le `GlobalExceptionHandler`. |
| B6 | (ce commit) | `EtatSecuriteService` et `GET /api/parametres/securite/etat` (`lireEtatSecurite`). Conditions de branchement : fournisseur disponible, 0 compte sans numéro, au moins 2 comptes DIRECTION actifs avec numéro. |
| B7 | (ce commit) | Collection `notifications` ; types en code (`TypesNotification`) ; paramètre daté `notifications.canaux` (module « notifications », lu comme « securite »). `ProductionNotifications` : transaction obligatoire, comptes actifs seulement, un événement `NOTIFICATION_CREEE` par canal. Consommateurs `CanalAppConsommateur`, `CanalEmailConsommateur` (`SANS_ADRESSE`, `ECHEC` puis nouvel essai) et `CanalSmsConsommateur` (`NON_DISPONIBLE`, `SANS_ADRESSE`). `MesNotificationsService` et 4 routes `/api/moi/notifications`. `JwtChannelInterceptor` : principal = `compteId`. `CongeNotificationService` résout l'e-mail en compte. |
| B8 | (ce commit) | **Stock** : `NotificationsBonsPersistees`. La création notifie les gestionnaires (VALIDATION `stock.workflowValidation`) par e-mail. La soumission notifie les gestionnaires sauf l'auteur. La validation, le refus, la reprise et l'annulation notifient le créateur, sauf s'il en est l'auteur. `MailCreationBonConsommateur` est supprimé et `BonMailNotificationService` ne fait plus que composer le courriel. `StockNotificationService` garde la seule diffusion `/topic/stock-validations`. **Terrain** : `AlerteService` publie `ALERTE_TERRAIN_OUVERTE`, `ESCALADEE` et `RESOLUE` avec l'écriture de l'alerte ; `AlertesTerrainDiffusionConsommateur` (topic) et `AlertesTerrainNotificationsConsommateur` (destinataire) ; `TerrainNotificationService.notifierDestinataire` et `NotificationTerrain` sont supprimés ; `DetectionAlertesJob` passe par le même chemin. **ArchUnit** : `NotificationsParConsommateursArchTest`. |
| B9 | (ce commit) | `IndexesAttendus` : 4 index (`notifications.destinataire_lue_creeLe`, `sms_envoyes.compteId_le`, `numeroEmpreinte_le`, `expireLe_ttl`), ChangeUnit `0117-index-notifications`. `application.yml` lit `SECURITE_DOUBLE_AUTHENTIFICATION_ACTIVE` (test `VariablesExploitation1kTest`). `.env.example` : `SMS_FOURNISSEUR=aucun`, `SECURITE_DOUBLE_AUTHENTIFICATION_ACTIVE=false`. Annexe 1k de `basculement-v3.md`. CLAUDE.md et `lot-1-conception.md` mis à jour. |

## 2. Migrations

Aucune migration de données (§5 du plan) : le drapeau `doubleAuthentification` de chaque compte vient des profils et il est recalculé à chaque modification d'un profil. `MigrationDroitsIT` (5 / 5) et `MigrationDirectriceIT` (2 / 2) sont rejoués sans changer aucune décision. L'oracle des destinataires du mail de création d'un bon lit désormais les comptes rendus par `BonMailNotificationService.gestionnaires()` et compare leurs e-mails : la décision comparée reste la même. Index : ChangeUnit `0117`, et `IndexesAttendusIT` compte 145 index (141 + 4). Le téléphone des comptes a déjà son index unique depuis 1g (`telephone_unique`), donc `detecter-doublons.js` ne change pas.

## 3. Tests

Nouveaux tests ou tests modifiés depuis B1 à B4 (19 de plus : 1 416 → **1 435 attendus**) :

| Classe | Tests | Ce qu'elle vérifie |
|---|---|---|
| `TelephoneSecuriteIT` | 7 | Titulaire : 202, puis code, puis 200. Refus. Verrouillage après 3 mots de passe faux. DIRECTION avec motif : l'étape de connexion est invalidée et le numéro peut être retiré. Gardes 403 et 401. Numéro masqué pour un ADMIN seul (`_masques`), visible pour DIRECTION. Recalcul par `PUT /api/parametres/profils/{id}`. Aucun numéro en clair dans `journal_acces` ni dans `journal_audit`. |
| `DirectriceSansFournisseurIT` | 4 (+2) | Titulaire sans fournisseur : enregistrement direct. État de sécurité `aucun`. |
| `EtatSecuriteIT` | 3 | Comptage, conditions de branchement, accès 401, 403 et 200. |
| `NotificationsIT` | 5 | Soumission : gestionnaires notifiés, auteur exclu, poussée STOMP au `compteId`. Refus : le créateur est notifié, pas ses propres actions. Lu / non lu, tout lu, isolation entre comptes (404), 401. Alerte Terrain : le destinataire reçoit sa notification et le topic reste. Canaux par paramètre daté : SMS envoyé (factice), `SANS_ADRESSE` sans numéro, type coupé, aucun texte dans `sms_envoyes`. |
| `PanneSmtpIT` | 1 | Bon créé. L'e-mail d'un destinataire échoue : `ECHEC`, événement à réessayer, tentative 1. L'autre destinataire reçoit son e-mail. Au nouvel essai, l'e-mail réussit (2 tentatives) et l'autre destinataire ne reçoit pas de second envoi. |
| `NotificationsParConsommateursArchTest` | 2 | `ProductionNotifications.notifier` n'est appelé que par des `ConsommateurEvenement` ; aucune `Notification` n'est construite hors du module des notifications. |
| `VariablesExploitation1kTest` | 2 | `SECURITE_DOUBLE_AUTHENTIFICATION_ACTIVE` et `SMS_FOURNISSEUR` sont bien lues. |
| `JwtChannelInterceptorTest` | 6 (+1) | Principal = `compte-42` ; un jeton sans `compteId` est refusé. |
| `BonMailNotificationServiceTest` | 7 (13 avant) | Destinataires (comptes) et contenu du courriel. Les tests de l'envoi avalé sont retirés : l'envoi est passé au canal EMAIL. |
| `ConsommateursBonsTest` | 5 | La soumission passe par la diffusion seule ; création, soumission et décisions deviennent des notifications persistées. |
| `AnnulationBonIT`, `AnnulationConcurrenteIT` | 6, 1 | Assertion « tous les événements traités », hors canal EMAIL (pas de SMTP en test), et aucun événement `EN_ERREUR`. Le dispatcher tourne en boucle bornée. |
| `IndexesAttendusIT` | 1 | 145 index. |
| `E2eGardeFouTest` | 2 | Le garde-fou des jeux e2e refuse `cleanic`, `pointage_cleanic`, `cleanic_prod_e2e_copie`, `cleanic_e2e_ab12`, `cleanic_3e2e91ab`, `cleanic_e2e.bak`, `e2e`, un nom vide ou nul ; il accepte `cleanic_e2e` et `CLEANIC_ESSAI_E2E`. |
| `E2eSeedIT` | 4 | Garde-fou e2e : la base `cleanic_prod_e2e_copie_…` est refusée ; les bases d'essai se terminent par `_e2e` (voir §5). |
| `AnnulationBonIT`, `AnnulationInventaireIT`, `AnnulationConcurrenteIT`, `PerimetreEtSortieIT`, `ContratsClientsIT`, `NotificationsIT` | — | Outbox traitée jusqu'à épuisement (`OutboxDeTest`, 20 lots au plus), assertions inchangées (voir §5). |

Tests ciblés verts (B5 à B9) :
- tous ceux du tableau ;
- `MigrationDroitsIT` 5, `MigrationDirectriceIT` 2 ;
- `IdentiteComptesIT` 4, `GestionComptesSecuriteIT` 6, `ProfilsDirectionAdminIT` 8 ;
- `DoubleAuthentificationIT` 11, `AucunCodeEnClairIT` 1, `UrgenceDoubleAuthentificationIT` 1, `SecretsRequisVerificateurTest` 8 ;
- `RoutesPubliquesIT` 3, `RoutesSuppressionIT` 1, `ProfilProdSecuriteIT` 2, `ContratOpenApiExportIT` 1, `ParametresSecuriteIT` 2 ;
- `NiveauxExplicitesArchTest` 2, `SuppressionsInterditesArchTest` 2, `AucuneValeurCleanicTest` 1, `AucunSecretLitteralTest` 3 ;
- `BonWorkflowServiceIT` 16, `InventaireWorkflowServiceIT` 5, `OutboxIT` 9, `RegistrePiecesIT` 2, `AnnulationInventaireIT` 6, `BonSortieSiteHorsReferentielIT` 7 ;
- `DetectionAlertesJobTest` 3, `ParametresEscaladeIT` 4, `PointageTerrainServiceTest` 2, `AffectationStatutSchedulerIT` 9, `PlanificationConfigTest` 3 ;
- `CongeWorkflowServiceTest`, `ParametreServiceTest` 15, `ParametreServiceIT` 3, `JournalAuditIT` 4, `PerimetreEtSortieIT` 4, `IndexesAttendusIT` 1, `MongockSpikeIT` 5, `FournisseurSmsFacticeIT` 4.

## 4. Contrats d'API modifiés (à annoncer au front)

| Route ou canal | Changement |
|---|---|
| `POST /api/login` | 202 `{deuxiemeFacteurRequis, defi, telephoneMasque, expireDansSecondes}` quand le second facteur est exigé (B4). |
| `POST /api/login/deuxieme-facteur`, `/renvoyer` | Nouvelles routes publiques (B4). Codes d'erreur : 401 `CODE_INVALIDE`, `CODE_EXPIRE` ou `DEFI_INVALIDE`, 423 `COMPTE_VERROUILLE`, 429 `ENVOIS_LIMITES`, 503 `SMS_INDISPONIBLE`. |
| `GET /api/moi/notifications` (`listerMesNotifications`), `GET /notifications/non-lues/nombre` (`compterMesNotificationsNonLues`), `POST /notifications/{id}/lue` (`marquerNotificationLue`), `POST /notifications/tout-lu` (`marquerToutesNotificationsLues`) | Nouvelles routes. Liste en `PageResponse<NotificationDto>` (`id, type, titre, message, lien, objetType, objetId, lue, lueLe, creeLe`, sans les canaux). |
| `GET/POST /api/moi/telephone-securite` (`lireMonTelephoneSecurite`, `changerMonTelephoneSecurite`), `POST /telephone-securite/verifier` (`verifierMonTelephoneSecurite`) | Nouvelles routes. 202 avec une étape de vérification quand un fournisseur est disponible, sinon 200. |
| `POST /api/parametres/comptes/{id}/telephone-securite` (`changerTelephoneSecuriteCompte`) | Nouvelle route, réservée à DIRECTION (403 `RESERVE_DIRECTION`, 403 `AUTO_MODIFICATION`). |
| `GET /api/parametres/securite/etat` (`lireEtatSecurite`, tag `parametres-securite`) | Nouvelle route. |
| `GET /api/developpement/sms` | Nouvelle route, hors prod. |
| `CompteDto` | Gagne `telephoneSecurite` (masqué), `telephoneSecuriteRenseigne` et `doubleAuthentification`. |
| STOMP | Le principal devient l'identifiant du compte. Nouvelle file `/user/queue/notifications`. **`/user/queue/notifications-stock` et `/user/queue/notifications-terrain` ne reçoivent plus rien.** `/topic/stock-validations` et `/topic/alertes-terrain` sont inchangés. |

## 5. Écarts avec le plan (reportés dans `lot-1-conception.md`, section 1k)

- **Écarts 1 à 6 du plan** : acceptés le 28/12, recopiés dans la conception.
- **Test ArchUnit de la règle 3** (correction du 29/12) : j'avais écrit que ce test n'existait pas. **C'est faux.** Il existe depuis 1b : c'est le second test de `SuppressionsInterditesArchTest` (`regle_3_pas_d_appel_aux_services_d_ecriture_d_un_autre_module`, liste explicite des services d'écriture de stock, RH, Terrain et Production chimie). Il a d'ailleurs fait échouer un passage en 1e (B8, panneau du Stock qui dépendait de services Chimie et Terrain). Je l'avais cherché sous un nom de classe à lui, d'où l'erreur. En 1k :
  - ce test passe (2 / 2) : B5 à B9 n'ajoutent aucun appel d'un module au service d'écriture d'un autre ;
  - il n'a pas besoin d'être modifié : les consommateurs Stock et Terrain appellent `ProductionNotifications`, ce qui est le schéma voulu par D14, pas une violation de la règle 3 ; y inscrire le module « notifications » ferait signaler ces consommateurs à tort ;
  - `NotificationsParConsommateursArchTest` reste, en **complément** : il vérifie la règle propre à D14, que seul un consommateur d'événements produit une notification.
- **`Droits.effectifs()` mémorisé par requête** (B5) : ce changement n'était pas prévu. Le masquage `COORDONNEES` du numéro dans `CompteDto` relisait les droits pour chaque compte d'une liste (`IdentiteComptesIT` : 124 lectures au lieu de 2). Hors requête (jobs, consommateurs), rien n'est mémorisé.
- **Variable `SECURITE_DOUBLE_AUTHENTIFICATION_ACTIVE`** (B9) : sans référence explicite dans `application.yml`, la liaison souple de Spring aurait attendu `SECURITE_DOUBLEAUTHENTIFICATION_ACTIVE`, et la procédure d'urgence n'aurait eu aucun effet. La référence est ajoutée et testée.
- **Escalade Terrain sans destinataire** : sans destinataires paramétrés (`terrain.escalade.*` vides), une alerte escaladée n'a pas de compte destinataire, donc pas de notification : seule la diffusion du topic part. C'est le comportement d'avant 1k, aucun changement.
- **Correctif mémoire des tests** : non prévu, fait à votre demande du 28/12 (voir §0).
- **Premier passage de la suite B5 à B9 (29/12)** : arrêté après 347 tests sur 1 433, avec 1 échec et 1 ignoré.
  - **Arrêt et test ignoré** : un `OutOfMemoryError` dans `RapportABlanc1iScriptIT` (le test « ignoré » est celui qui tournait) a arrêté l'exécuteur de test. Aucun `failFast` ni `maxFailures` n'est en cause. La mémoire était prise par le modèle ArchUnit de `NotificationsParConsommateursArchTest` (116 Mo mesurés), gardé dans un champ statique jusqu'à la fin de la suite. Corrigé par une libération en `@AfterAll`, ici et dans `SuppressionsInterditesArchTest` (voir `outillage.md` §2.6).
  - **`E2eSeedIT`** : le garde-fou n'a pas changé depuis 1i (`E2eGardeFou`, `application-e2e.yml`, ressources de test et ChangeUnits `91xx` : aucune différence depuis `76c44fb`). Le test tirait le nom de la base « non e2e » au hasard en hexadécimal (`cleanic_` plus 8 caractères), qui contient « e2e » environ une fois sur 700 : le garde-fou acceptait alors la base, à raison, et le test échouait. Cette cause ne peut plus être prouvée, car les résultats du passage ont été écrasés par le test ciblé suivant ; aucune autre cause n'a été trouvée, et le test passe seul. Corrigé dans le test seulement : un suffixe en chiffres, l'assertion que le nom ne contient pas « e2e », et `E2eGardeFouTest`. Le garde-fou reste tel quel.
  - **Garde-fou e2e renforcé** (consigne du 29/12) : `E2eGardeFou` n'accepte plus qu'un nom de base **qui se termine par `_e2e`** (casse ignorée), au lieu d'un nom qui contient « e2e ». Une copie de production nommée `cleanic_prod_e2e_copie` était acceptée auparavant ; elle est refusée (`E2eSeedIT`, `E2eGardeFouTest`). La base du profil e2e (`cleanic_e2e`) et celle du lanceur du front ne changent pas. Les bases d'essai d'`E2eSeedIT` deviennent `cleanic_<hasard>_e2e`.
- **Deuxième passage de la suite B5 à B9 (29/12)** : 1 435 tests en 23 min 40 s, 0 ignoré, 1 échec : `AnnulationBonIT`, ligne 138 (« tous les événements traités hors canal e-mail » : 0 attendu, 17 trouvés).
  - **Ce n'est pas un défaut de B8.** Toutes les assertions sur la pièce passent : stock re-crédité dans la transaction, mouvement inverse, bon conservé, registre ANNULEE. Le code de l'annulation est inchangé depuis 1i, et `NotificationsBonsPersistees` est un consommateur de `PIECE_ANNULEE` qui tourne après coup, dans sa propre transaction : il ne peut ni empêcher ni modifier l'effet de la pièce.
  - **Cause : le test comptait trop strictement.** Il n'appelait le dispatcher qu'une fois (un lot de 50 au plus), alors que les notifications publient leurs événements de canal pendant le lot. Reproduit avec 20 gestionnaires en base : 20 événements `NOTIFICATION_CREEE APP` restaient à traiter (0 tentative, aucun en erreur). Seul, le test passait, faute de destinataires.
  - **Correction, dans les tests seulement** (accord du 29/12) : `config/OutboxDeTest.traiterJusquaEpuisement`, appliqué à tous les tests qui appelaient le dispatcher une fois puis vérifiaient un effet ou « 0 restant ». Avec 40 gestionnaires en base, `AnnulationBonIT` passe 6 / 6. Les assertions « registre ANNULEE », « tous les événements traités hors canal e-mail » et « aucun en erreur » sont gardées telles quelles.

## 6. Exploitation

Annexe 1k de `docs/exploitation/basculement-v3.md`, pour le prestataire. Chaque commande a été vérifiée contre `docker-compose.yml` : service `springboot`, conteneurs `springboot-backend` et `mongo`, `env_file: .env`, variables `MONGO_INITDB_ROOT_*` du conteneur `mongo`. L'annexe contient :
- les variables de `.env` ;
- `0117-index-notifications` en `EXECUTED` ;
- la ligne WARN « Fournisseur SMS : aucun » attendue ;
- le contrôle `securite-apres-1k.txt` (nombres seulement) ;
- la vérification fonctionnelle : connexion de la Directrice par mot de passe seul, e-mails des bons réessayés ;
- les **conditions de branchement** : 0 compte sans numéro, au moins 2 comptes DIRECTION actifs avec numéro ;
- la **procédure d'urgence** : `.env` à `false`, `docker compose up -d springboot`, `printenv`, contrôle de connexion dans le journal des accès, numéro corrigé dans l'application, retour à `true` ;
- les résultats à renvoyer, ajoutés à la liste générale.

Le branchement du vrai fournisseur sera une procédure à part, livrée avec sa classe.

## 7. Ce qui reste et questions

- **Écrans F1 à F6**, après votre accord :
  - client régénéré ;
  - étape du code sur les deux écrans de connexion ;
  - cloche ;
  - abonnements morts retirés ;
  - carte « Sécurité et SMS », numéro dans Comptes et Mon compte, libellés du journal des accès, écran « SMS de développement » ;
  - e2e avec le profil e2e en double authentification active et le jeu `9108`.
- **e2e** : le mail est désactivé en profil e2e, donc les événements du canal EMAIL réessaient puis passent en `EN_ERREUR`. C'est sans effet sur les parcours, mais ils resteront visibles dans la supervision de l'outbox.
- **Direction** : l'Annexe B ci-dessous (choix du fournisseur, délégué DIRECTION) et la liste des alertes critiques à envoyer par SMS, le cas échéant.

## 8. Commits et suite complète

| Commit | Étape | Suite |
|---|---|---|
| `1d06426` | B1 à B4, correctif mémoire | 1 416 / 0, 20 min (28/12) |
| — | B5 à B9, premier passage (29/12) | arrêté à 347 tests : manque de mémoire (modèle ArchUnit de 116 Mo gardé en statique), 1 échec `E2eSeedIT` (nom de base aléatoire) ; voir §5 |
| — | B5 à B9, deuxième passage (29/12) | 1 435, 1 échec (`AnnulationBonIT`, outbox en un lot), 0 ignoré, 23 min 40 s ; voir §5 |
| (ce commit) | B5 à B9, correctifs des tests (outbox jusqu'à épuisement, ArchUnit libéré) et garde-fou `_e2e` | **1 435 / 0, 0 ignoré** (troisième passage, 29/12 : BUILD SUCCESSFUL, 242 classes, de 12:15:31 à 12:30:07 UTC) |

## 9. Écrans cassés en production (version actuelle)

Pour information seulement, **sans correction sur `main`** (même règle que `1i-fichiers.md` §10). Il n'existe pas de branche `master` dans ce dépôt. Le constat est tiré du code de `main`, sans test sur le serveur.

| Écran | Défaut | Effet |
|---|---|---|
| Exploitation Terrain (alertes) et Stock (bons) : notifications ciblées | Sur `main`, `WebSocketConfig` n'a aucun intercepteur STOMP, donc aucun principal n'est posé à la connexion. `TerrainNotificationService` envoie à `convertAndSendToUser(destinataireId, "/queue/notifications-terrain", …)` et `StockNotificationService` à `convertAndSendToUser(destinataireEmail, …)`. | Aucune notification ciblée n'arrive jamais. Seules les diffusions `/topic/*` sont reçues. Corrigé en V3 par 1k (principal = compte, notifications persistées). |

## Annexe B. À transmettre à la Direction (choix du fournisseur SMS)

1. **Identifiants techniques** : type d'API (REST ou SMPP), clé et secret ou compte, URL, environnement d'essai (« sandbox »), restriction par adresse IP du serveur (à voir avec le prestataire).
2. **Nom d'expéditeur** : nom alphanumérique de 11 caractères au plus (par exemple « POINTIC »), à enregistrer auprès de l'opérateur, avec son délai d'obtention ; ou numéro court.
3. **Numéros** : format `+221` et préfixes mobiles ; couverture d'Orange, de Free et d'Expresso ; numéros étrangers ou non.
4. **Coût** : prix par SMS (un message de plus de 160 caractères, ou de 70 avec accents, compte double), prépayé ou facturé, alerte de solde. Volume estimé :
   - environ 5 comptes en double authentification, soit 150 à 300 SMS par mois ;
   - 240 agents à activer (1m) ;
   - les alertes éventuelles.
5. **Délivrabilité** : taux annoncé, délai de remise (moins de 30 s attendu), accusés de réception, nouvel essai côté fournisseur, engagement de disponibilité, support.
6. **Données et contrat** : lieu de traitement, durée de conservation des messages chez le fournisseur, clause de confidentialité (déclaration CDP).
7. **Options** : WhatsApp ; alertes critiques à envoyer par SMS (lesquelles).
8. **Deuxième compte DIRECTION (délégué)**, à désigner avant l'activation de la double authentification. Seul un compte DIRECTION peut changer le numéro d'un autre compte DIRECTION. Sans délégué, la perte du téléphone de la Directrice imposerait la procédure d'urgence du prestataire.

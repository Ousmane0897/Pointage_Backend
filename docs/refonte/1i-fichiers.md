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
| B1 à B3 | (à venir) | `StockageFichiers` sur GridFS, `fichiers`, `CategorieFichier` et types admis, paramètre `fichiers.tailleMaxMo` (10 Mo, module « fichiers » lisible par tout compte connecté), `ControleAccesFichier`, `FichierService`, `/api/fichiers`, `CONSULTATION_FICHIER` au journal des accès, index `0116` (fichiers, `fs.files`, `fs.chunks`, avancé de B6 : sans lui, le premier dépôt crée seul les index de GridFS et `IndexesAttendusIT` les voit non déclarés) |

| B4 | (à venir) | Façades : les 12 emplacements qui ont une route écrivent dans GridFS seulement et lisent `fichierId` d'abord, les octets d'avant 1i ensuite (`FichierService.place`) ; réponse commune `ReponseFichier` (flux, `Content-Length`, nom échappé) ; `DELETE …/contrats/{id}/fichier` et `DELETE …/matieres-premieres/{id}/fiche-securite` remplacés par `POST …/retirer {motif}` (même droit) ; operationId et réponses binaires déclarés ; `TerrainExceptionHandler` traduit `FichierException`. Test `FacadesFichiersOctetParOctetIT` (11 routes, mêmes octets et en-têtes avant et après reprise, écriture nouvelle, remplacement, retrait, type refusé, signature, remplacement et retrait d'un élément non repris : copie unique au premier accès) |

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

## 11. Écrans cassés en production (version actuelle)

Pour information seulement, **sans correction sur `main` / `master`** (même règle que `1d2-convergence.md` §6 et `1e-articles.md` §11). Constats tirés du code de `main` et `master`, non rejoués sur le serveur.

| Écran | Défaut | Effet |
|---|---|---|
| RH › Dossier employé › fiche, onglet **Documents** | Le lien « ouvrir » d'un document est `<a [href]="doc.fichierUrl" target="_blank">`, où `fichierUrl` vaut le chemin **relatif** `/api/gestion-personnel/documents/{id}/telecharger` (`DocumentEmployeService`) : ouvert depuis le front, il vise l'adresse du front et non celle de l'API, et un lien ne porte pas le jeton | Le document ne s'ouvre pas : page introuvable du front, ou 401 si le front et l'API partagent l'adresse. À corriger en 1i par `app-pieces-jointes` (lecture par blob avec le jeton, F4) |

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

## 11. Écrans cassés en production (version actuelle)

Pour information seulement, **sans correction sur `main` / `master`** (même règle que `1d2-convergence.md` §6 et `1e-articles.md` §11). Constats tirés du code de `main` et `master`, non rejoués sur le serveur.

| Écran | Défaut | Effet |
|---|---|---|
| RH › Dossier employé › fiche, onglet **Documents** | Le lien « ouvrir » d'un document est `<a [href]="doc.fichierUrl" target="_blank">`, où `fichierUrl` vaut le chemin **relatif** `/api/gestion-personnel/documents/{id}/telecharger` (`DocumentEmployeService`) : ouvert depuis le front, il vise l'adresse du front et non celle de l'API, et un lien ne porte pas le jeton | Le document ne s'ouvre pas : page introuvable du front, ou 401 si le front et l'API partagent l'adresse. À corriger en 1i par `app-pieces-jointes` (lecture par blob avec le jeton, F4) |

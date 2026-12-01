# Lot 1 — Sous-branche 1g : comptes, profils, droits à 5 niveaux, masquage, journal des accès

Branche `refonte/v3-1g-droits`, créée le 01/12/2026 dans les deux dépôts : backend depuis `ad2f60b`, front depuis `9bb927a`. Elle met en œuvre la conception `docs/refonte/lot-1-conception.md` : D9, D6 pour le journal des accès, section 1g et décisions du 01/12 sur la Directrice. Lignes F010, F011, F012 et F018. Plan validé le 01/12, avec les corrections C1 à C7.

> **Compte rendu intermédiaire : point d'arrêt 1**, après le préalable Jest. La suite (backend, puis écrans) attend ton accord.

## 1. Préalable : tests unitaires du front passés de Karma à Jest

| Étape | Commit (front) | Contenu |
|---|---|---|
| J1 + J2 | `71bc410` | Outillage Jest et conversion des 48 specs |
| J3 | `a748b04` | CI (`ci-refonte.yml`) et `CLAUDE.md` du front |

**Outillage**
- Paquets : `jest` 29.7, `jest-preset-angular` 14.6 (compatible Angular 19.2), `jest-environment-jsdom`, `@types/jest`.
- Paquets retirés : `karma*`, `jasmine-core` et `@types/jasmine`. La cible `test` d'`angular.json` et `src/test.ts` sont supprimés.
- `npm test` joue toutes les suites (`jest.config.js`).
- `npm run test:ci` utilise `jest.ci.config.js`, qui reprend la même liste de 7 suites exclues que l'ancienne configuration Karma `ci`.
- `setup-jest.ts` ajoute deux éléments absents de jsdom : `global = window`, dont STOMP a besoin (comme `src/polyfills.ts`), et `crypto.randomUUID`, utilisé par `PointageService` pour l'identifiant d'appareil.

**Conversion**
- Les conversions ont été faites par un script, puis reprises à la main :
  - `jasmine.createSpyObj` devient `creerEspion`, une aide typée dans `src/testing/espions.ts` qui renvoie un `jest.Mocked<T>` ;
  - `jasmine.SpyObj` devient `jest.Mocked` ;
  - `.and.returnValue`, `.and.callFake` et `.and.callThrough` deviennent `mockReturnValue`, `mockImplementation` et `jest.spyOn` ;
  - `toBeTrue()` / `toBeFalse()` deviennent `toBe(true)` / `toBe(false)` ;
  - `jasmine.any` devient `expect.any`, et `spyOnProperty` devient `jest.spyOn(…, 'get')`.
- **Piège évité** : un `spyOn` Jasmine sans `.and` remplace la méthode, alors que `jest.spyOn` l'appelle. Ces cas sont convertis en `jest.spyOn(...).mockImplementation()` pour garder le même comportement.
- `withContext` n'existe pas sous Jest. Les deux assertions concernées comparent maintenant un objet `{statut, résultat}`, ce qui garde le contexte dans le message d'échec.
- Les 33 fichiers touchés sont rendus propres au lint strict (`lint:modifies`). Il y avait 32 erreurs anciennes, surtout des `any`.

**Résultats**

| Mesure | Karma (avant) | Jest (après) |
|---|---|---|
| `npm run test:ci` | **320 / 320** | **320 / 320** |
| Suite complète | — (la référence d'`outillage.md` date d'avant 1c) | 325 / 345, seulement dans les 7 suites exclues |
| `ng build` | vert | vert |
| `lint:modifies` | — | vert, 33 fichiers |

- Le nombre de tests par fichier est identique à celui des sources, sauf pour deux suites qui créent leurs tests par boucle (`conge-permissions`, `stock-v2-pieces`). Karma les comptait aussi.
- **Écart avec le brief** : celui-ci annonçait 294 tests dans `test:ci`. Le nombre réel au départ était 320 : 1c en a ajouté 26 après le compte rendu de l'outillage. La cible retenue est donc 320.
- La mise à jour d'`outillage.md` §6 est faite.

## 2. Suite prévue

Avec ton accord, le travail continue par le backend, dans l'ordre du plan :
- B0 : export du contrat OpenAPI ;
- B1 à B14 : catalogue et modèle, profils de départ, `Droits` à niveaux, contrôles de rôle, migration en deux ChangeUnits, masquage en lecture, en écriture et dans les exports, API des comptes et des profils, sortie d'un employé, jetons, `/api/moi`, journal des accès et périmètre, tests de la section 1g, documentation.

Le point d'arrêt 2 viendra ensuite. J'y présenterai notamment :
- la liste `DIFFERENCES_IMPOSEES_PAR_LE_CDC` de la Directrice ;
- les routes POST de lecture passées en LECTURE.

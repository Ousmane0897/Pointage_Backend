// Contrôles après les migrations du lot 1 / 1d-2 — LECTURE SEULE (annexe 1d-2 de basculement-v3.md).
//
// À jouer par le prestataire après le démarrage de la V3, après les contrôles 1d, puis à renvoyer :
//
//   mongosh "<URI>" --quiet --file ops/mongo/controles-apres-1d2.js > ~/sauvegardes/controles-apres-1d2.txt
//
// Comptages seulement, aucune donnée personnelle. Lignes au format « clé : nombre ».
// Attendus : les lignes marquées (attendu 0) valent 0 ; les autres sont égales aux lignes du rapport à
// blanc 1d-2 indiquées entre crochets (références laissées telles quelles, à corriger à l'écran).

const existe = c => db.getCollectionNames().includes(c);
const ligne = (cle, n) => print(`${cle} : ${n}`);
const idTexte = v => (v && v._bsontype === 'ObjectId') ? v.toHexString() : String(v);
const renseigne = v => v !== null && v !== undefined && String(v).trim() !== '';
const idsFiches = new Set(db.dossiers_employes.find({}, { _id: 1 }).toArray().map(f => idTexte(f._id)));
const idsComptes = new Set(db.comptes.find({}, { _id: 1 }).toArray().map(c => idTexte(c._id)));

// 1. Comptes reliés à une fiche qui gardent une copie de l'identité (0037)
ligne('comptesReliesAvecCopieIdentite (attendu 0)', db.comptes.find({
  type: { $in: ['INTERNE', 'AGENT'] }, aRelier: { $ne: true }, employeId: { $nin: [null, ''] },
  $or: [{ prenom: { $exists: true } }, { nom: { $exists: true } }, { poste: { $exists: true } }]
}, { employeId: 1 }).toArray().filter(c => idsFiches.has(idTexte(c.employeId))).length);

// 2. Fiches qui stockent encore le nom du supérieur (0038)
ligne('fichesAvecNomSuperieur (attendu 0)', db.dossiers_employes.countDocuments({ superieurHierarchiqueNom: { $exists: true } }));
let supMorts = 0, supSoi = 0;
db.dossiers_employes.find({ superieurHierarchiqueId: { $nin: [null, ''] } }, { superieurHierarchiqueId: 1 }).forEach(f => {
  if (!renseigne(f.superieurHierarchiqueId)) return;
  const sup = idTexte(f.superieurHierarchiqueId);
  if (sup === idTexte(f._id)) supSoi++; else if (!idsFiches.has(sup)) supMorts++;
});
ligne('superieursInexistants [0038 referencesMortes]', supMorts);
ligne('superieursSoiMeme [0038 superieurSoiMeme]', supSoi);

// 3. Contrôles Terrain dont le contrôleur désigne encore un compte (0036)
let ctrlCompte = 0, ctrlMorts = 0;
if (existe('terrain_controles')) {
  db.terrain_controles.find({ controleurEmployeId: { $nin: [null, ''] } }, { controleurEmployeId: 1 }).forEach(d => {
    const ref = idTexte(d.controleurEmployeId);
    if (idsFiches.has(ref)) return;
    if (idsComptes.has(ref)) ctrlCompte++; else ctrlMorts++;
  });
}
ligne('controlesTerrainControleurEstUnCompte (attendu 0)', ctrlCompte);
ligne('controlesTerrainReferencesMortes [0036 referencesMortes]', ctrlMorts);

// 4. Références mortes des pièces (0035, rien n'a été écrit)
let mortes = 0;
[['sanctions', 'employeId'], ['besoins_formation', 'employeId'], ['evaluations_periodiques', 'employeId'],
  ['evaluations_periodiques', 'evaluateurId'], ['production_chimie_ordres_fabrication', 'operateurResponsableId'],
  ['production_chimie_controles_qualite', 'controleurId'], ['terrain_evenements_materiel', 'technicienEmployeId'],
  ['terrain_maintenances_programmees', 'technicienEmployeId']].forEach(([c, champ]) => {
  if (!existe(c)) return;
  db.getCollection(c).find({ [champ]: { $nin: [null, ''] } }, { [champ]: 1 }).forEach(d => {
    if (renseigne(d[champ]) && !idsFiches.has(idTexte(d[champ]))) mortes++;
  });
});
ligne('piecesVersFicheInexistante [0035 REFERENCE_MORTE]', mortes);
print('Fin des contrôles 1d-2 (lecture seule, aucune donnée personnelle affichée).');

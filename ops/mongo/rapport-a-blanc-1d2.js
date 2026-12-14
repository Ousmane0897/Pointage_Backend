// Rapport à blanc des migrations du lot 1 / 1d-2 — LECTURE SEULE (annexe 1d-2 de basculement-v3.md).
//
// À jouer par le prestataire sur la base de production AVANT le basculement de la V3, après le
// rapport à blanc 1d, puis à renvoyer à l'équipe de développement :
//
//   mongosh "<URI>" --quiet --file ops/mongo/rapport-a-blanc-1d2.js > ~/sauvegardes/rapport-a-blanc-1d2.txt
//
// Simule, sans rien écrire, les règles des migrations 0035 (références des pièces), 0036 (contrôleur
// des contrôles Terrain), 0037 (copies de l'identité des comptes reliés) et 0038 (nom du supérieur
// hiérarchique). Affiche seulement des comptages et des motifs : aucun nom, téléphone, e-mail ni
// identifiant. Aucun rattachement par le nom n'est simulé : il n'y en a pas.
//
// ⚠ 0037 ne compte que les comptes DÉJÀ reliés à une fiche au moment du rapport ; ceux que la 0034
// reliera au basculement voient leurs copies effacées par la 0034 elle-même.
//
// Lignes au format « [migration] clé : nombre », reprises telles quelles par RapportABlanc1d2ScriptIT.

const collections = new Set(db.getCollectionNames());
const existe = c => collections.has(c);
const docs = (c, filtre, projection) => existe(c) ? db.getCollection(c).find(filtre, projection).toArray() : [];
const resultat = (migration, cle, n) => print(`[${migration}] ${cle} : ${n}`);
const idTexte = v => (v && v._bsontype === 'ObjectId') ? v.toHexString() : String(v);
const renseigne = v => v !== null && v !== undefined && String(v).trim() !== '';
const compteur = () => { const m = new Map(); return { plus: k => m.set(k, (m.get(k) || 0) + 1), val: k => m.get(k) || 0 }; };

const idsFiches = new Set(docs('dossiers_employes', {}, { _id: 1 }).map(f => idTexte(f._id)));

// --- 0035 : références des pièces vers les fiches (contrôle, sans écriture) ----------------------
{
  const refs = [['sanctions', 'employeId'], ['besoins_formation', 'employeId'],
    ['evaluations_periodiques', 'employeId'], ['evaluations_periodiques', 'evaluateurId'],
    ['production_chimie_ordres_fabrication', 'operateurResponsableId'],
    ['production_chimie_controles_qualite', 'controleurId'],
    ['terrain_evenements_materiel', 'technicienEmployeId'], ['terrain_maintenances_programmees', 'technicienEmployeId']];
  let controlees = 0, mortes = 0;
  refs.forEach(([c, champ]) => docs(c, { [champ]: { $exists: true, $nin: [null, ''] } }, { [champ]: 1 }).forEach(d => {
    if (!renseigne(d[champ])) return;
    controlees++;
    if (!idsFiches.has(idTexte(d[champ]))) mortes++;
  }));
  resultat('0035', 'referencesControlees', controlees);
  resultat('0035', 'REFERENCE_MORTE', mortes);
}

// --- 0036 : contrôleur des contrôles Terrain --------------------------------------------------
{
  const employeIdParCompte = new Map(docs('comptes', {}, { employeId: 1 }).map(c => [idTexte(c._id), c.employeId]));
  const n = compteur();
  docs('terrain_controles', { controleurEmployeId: { $exists: true, $nin: [null, ''] } }, { controleurEmployeId: 1 })
    .forEach(d => {
      const ref = idTexte(d.controleurEmployeId);
      if (idsFiches.has(ref)) return;
      if (!employeIdParCompte.has(ref)) { n.plus('referencesMortes'); return; }
      const e = employeIdParCompte.get(ref);
      if (renseigne(e) && idsFiches.has(idTexte(e))) n.plus('compteVersFiche'); else n.plus('compteSansFiche');
    });
  ['compteVersFiche', 'compteSansFiche', 'referencesMortes'].forEach(k => resultat('0036', k, n.val(k)));
  resultat('0036', 'COMPTE_SANS_FICHE', n.val('compteSansFiche'));
  resultat('0036', 'REFERENCE_MORTE', n.val('referencesMortes'));
}

// --- 0037 : copies de l'identité des comptes reliés ----------------------------------------------
{
  const n = compteur();
  docs('comptes', { type: { $in: ['INTERNE', 'AGENT'] } }, { employeId: 1, aRelier: 1, prenom: 1, nom: 1, poste: 1 })
    .forEach(c => {
      if (c.aRelier === true) { n.plus('aRelierLaisses'); return; }
      if (!renseigne(c.employeId)) return;
      if (!idsFiches.has(idTexte(c.employeId))) { n.plus('referencesMortes'); return; }
      if ('prenom' in c || 'nom' in c || 'poste' in c) n.plus('identiteEffacee');
    });
  ['identiteEffacee', 'aRelierLaisses', 'referencesMortes'].forEach(k => resultat('0037', k, n.val(k)));
  resultat('0037', 'REFERENCE_MORTE', n.val('referencesMortes'));
}

// --- 0038 : nom du supérieur hiérarchique --------------------------------------------------------
{
  const n = compteur();
  docs('dossiers_employes', {}, { superieurHierarchiqueId: 1, superieurHierarchiqueNom: 1 }).forEach(f => {
    if ('superieurHierarchiqueNom' in f) n.plus('nomsEffaces');
    if (!renseigne(f.superieurHierarchiqueId)) return;
    const sup = idTexte(f.superieurHierarchiqueId);
    if (sup === idTexte(f._id)) n.plus('superieurSoiMeme');
    else if (!idsFiches.has(sup)) n.plus('referencesMortes');
  });
  ['nomsEffaces', 'referencesMortes', 'superieurSoiMeme'].forEach(k => resultat('0038', k, n.val(k)));
  resultat('0038', 'REFERENCE_MORTE', n.val('referencesMortes'));
  resultat('0038', 'SUPERIEUR_SOI_MEME', n.val('superieurSoiMeme'));
}
print('Fin du rapport à blanc 1d-2 (lecture seule, aucune donnée personnelle affichée).');

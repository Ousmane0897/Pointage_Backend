// Contrôles après la migration du lot 1 / 1i — LECTURE SEULE (annexe 1i de basculement-v3.md).
//
// À jouer par le prestataire après le premier démarrage de la V3, après les contrôles 1f, puis à
// renvoyer :
//
//   mongosh "<URI>" --quiet --file ops/mongo/controles-apres-1i.js > ~/sauvegardes/controles-apres-1i.txt
//
// Comptages seulement : aucun nom de fichier, aucun contenu, aucun identifiant. Lignes au format
// « clé : nombre ». Attendus : les lignes marquées (attendu 0) valent 0 ; les autres sont égales aux
// lignes du rapport à blanc 1i indiquées entre crochets (moins les décisions du fichier
// 0055-fichiers-gridfs.csv, s'il y en a). Les lignes [info] n'ont pas d'attendu.
//
// Chaque empreinte est recalculée (sha256, module crypto de mongosh) deux fois : sur le contenu
// GridFS, lu morceau par morceau, et sur les anciens octets du document, encore présents jusqu'à la
// phase 2. Le script lit donc deux fois le volume des fichiers : compter environ le double de la
// durée du rapport à blanc.

const crypto = require('crypto');
const collections = new Set(db.getCollectionNames());
const existe = c => collections.has(c);
const ligne = (cle, n) => print(`${cle} : ${n}`);
const idTexte = v => (v && v._bsontype === 'ObjectId') ? v.toHexString() : String(v);
const MO = 1024 * 1024;
const ORIGINE = '0055-fichiers-gridfs';
const cle = (prefixe, suffixe) => prefixe + suffixe.split(/[_\s.-]+/).filter(m => m)
  .map(m => m.charAt(0).toUpperCase() + m.slice(1).toLowerCase()).join('');

// Identiques à FichiersGridFsMigration.EMPLACEMENTS (voir rapport-a-blanc-1i.js) ; nom = Fichier.emplacement
const EMPLACEMENTS = [
  { code: 'DOSSIER_PHOTO', collection: 'dossiers_employes', type: 'DOSSIER_EMPLOYE', forme: 'RACINE', octets: 'photo', fichierId: 'photoFichierId' },
  { code: 'CONTRAT_FICHIER', collection: 'contrats', type: 'CONTRAT_RH', forme: 'RACINE', octets: 'fichierContrat', fichierId: 'fichierContratFichierId' },
  { code: 'DOCUMENT_RH', collection: 'documents_employes', type: 'DOCUMENT_EMPLOYE', forme: 'RACINE', octets: 'fichier', fichierId: 'fichierId' },
  { code: 'ABSENCE_JUSTIFICATIF', collection: 'rh_absences', type: 'ABSENCE', forme: 'SOUS_DOCUMENT', conteneur: 'pieceJustificative', octets: 'data', fichierId: 'fichierId' },
  { code: 'SANCTION_PIECE', collection: 'sanctions', type: 'SANCTION', forme: 'TABLEAU', conteneur: 'piecesJointes', octets: 'contenu', fichierId: 'fichierId' },
  { code: 'ARTICLE_PHOTO', collection: 'articles', type: 'ARTICLE', forme: 'RACINE', octets: 'photo', fichierId: 'photoFichierId' },
  { code: 'ARTICLE_FICHE_TECHNIQUE', collection: 'articles', type: 'ARTICLE', forme: 'RACINE', octets: 'ficheTechnique', fichierId: 'ficheTechniqueFichierId' },
  { code: 'MATIERE_PREMIERE_FDS', collection: 'production_chimie_matieres_premieres', type: 'MATIERE_PREMIERE', forme: 'RACINE', octets: 'ficheSecurite', fichierId: 'ficheSecuriteFichierId' },
  { code: 'CONTROLE_CHIMIE_PHOTO', collection: 'production_chimie_controles_qualite', type: 'CONTROLE_CHIMIE', forme: 'TABLEAU', conteneur: 'photos', octets: 'contenu', fichierId: 'fichierId' },
  { code: 'CONTROLE_TERRAIN_PHOTO', collection: 'terrain_controles', type: 'CONTROLE_TERRAIN', forme: 'TABLEAU', conteneur: 'photos', octets: 'contenu', fichierId: 'fichierId' },
  { code: 'INTERVENTION_PHOTO', collection: 'terrain_interventions', type: 'INTERVENTION', forme: 'TABLEAU', conteneur: 'photos', octets: 'contenu', fichierId: 'fichierId' },
  { code: 'INTERVENTION_SIGNATURE', collection: 'terrain_interventions', type: 'INTERVENTION', forme: 'DATA_URL', conteneur: 'signatureClient', octets: 'dataUrl', fichierId: 'fichierId' },
  { code: 'SITE_CAHIER_DES_CHARGES', collection: 'sites_clients', type: 'SITE_CLIENT', forme: 'RACINE', octets: 'cahierDesChargesFichier', fichierId: 'cahierDesChargesFichierId' },
];
const COLLECTION_DU_TYPE = {};
EMPLACEMENTS.forEach(e => { COLLECTION_DU_TYPE[e.type] = e.collection; });
// Fichier.emplacement d'un élément (FichiersGridFsMigration.Emplacement.nomEmplacement)
const nomEmplacement = (e, i) => e.forme === 'RACINE' ? e.octets : e.forme === 'TABLEAU' ? `${e.conteneur}.${i}` : e.conteneur;
const codeDe = (type, emplacement) => {
  const e = EMPLACEMENTS.find(x => x.type === type && (nomEmplacement(x, -1) === emplacement
    || (x.forme === 'TABLEAU' && String(emplacement).startsWith(x.conteneur + '.'))));
  return e ? e.code : null;
};

const estBinaire = v => v !== null && typeof v === 'object' && v._bsontype === 'Binary';
function octetsDe(b) {
  const tampon = b.buffer;
  return (typeof b.position === 'number' && b.position < tampon.length) ? tampon.subarray(0, b.position) : tampon;
}
function decoderDataUrl(s) {
  if (typeof s !== 'string' || !s.trim()) return null;
  const v = s.indexOf(',');
  const b64 = (v >= 0 ? s.substring(v + 1) : s).trim();
  if (!/^[A-Za-z0-9+/]*={0,2}$/.test(b64) || b64.length % 4 === 1) return null;
  const o = Buffer.from(b64, 'base64');
  return o.length === 0 ? null : o;
}
const sha256 = o => crypto.createHash('sha256').update(o).digest('hex');

// --- Métadonnées et contenus GridFS ----------------------------------------------------------------
const fichiers = existe('fichiers') ? db.fichiers.find({}, { stockageRef: 1, sha256: 1, taille: 1, proprietaire: 1,
  emplacement: 1, statut: 1, origine: 1 }).toArray() : [];
const parId = new Map(fichiers.map(f => [idTexte(f._id), f]));
const depots = new Set(existe('fs.files') ? db.getCollection('fs.files').find({}, { _id: 1 }).toArray().map(d => idTexte(d._id)) : []);
const refs = new Set(fichiers.map(f => String(f.stockageRef)));

// 1. Chaque élément qui a des octets a un fichierId, et ce fichierId existe
let sansFichierId = 0, fichierIdInexistant = 0, empreinteOctetsDivergente = 0;
for (const e of EMPLACEMENTS) {
  if (!existe(e.collection)) continue;
  const champ = e.forme === 'RACINE' ? e.octets : `${e.conteneur}.${e.octets}`;
  const projection = e.forme === 'RACINE' ? { [e.octets]: 1, [e.fichierId]: 1 } : { [e.conteneur]: 1 };
  db.getCollection(e.collection).find({ [champ]: { $type: e.forme === 'DATA_URL' ? 'string' : 'binData' } }, projection)
    .batchSize(1).forEach(d => {
      const element = (valeur, fichierId) => {
        const contenu = e.forme === 'DATA_URL' ? decoderDataUrl(valeur) : (estBinaire(valeur) ? octetsDe(valeur) : null);
        if (!contenu || contenu.length === 0) return;
        const id = fichierId ? idTexte(fichierId) : null;
        if (!id) { sansFichierId++; return; }
        const f = parId.get(id);
        if (!f) { fichierIdInexistant++; return; }
        // Fichier copié par la 0055 : ses octets d'origine ont son empreinte
        if (f.origine === ORIGINE && (f.sha256 !== sha256(contenu) || Number(f.taille) !== contenu.length)) {
          empreinteOctetsDivergente++;
        }
      };
      if (e.forme === 'RACINE') element(d[e.octets], d[e.fichierId]);
      else if (e.forme === 'TABLEAU') (Array.isArray(d[e.conteneur]) ? d[e.conteneur] : [])
        .forEach(p => element(p && p[e.octets], p && p[e.fichierId]));
      else element((d[e.conteneur] || {})[e.octets], (d[e.conteneur] || {})[e.fichierId]);
    });
}
ligne('elementsAvecOctetsSansFichierId (attendu 0)', sansFichierId);
ligne('fichierIdInexistant (attendu 0)', fichierIdInexistant);
ligne('empreinteOctetsDivergente (attendu 0)', empreinteOctetsDivergente);

// 2. Chaque métadonnée a son propriétaire et son contenu
{
  const proprietaires = new Map();
  let sansProprietaire = 0;
  for (const f of fichiers) {
    const c = COLLECTION_DU_TYPE[f.proprietaire && f.proprietaire.type];
    if (!c || !existe(c)) { sansProprietaire++; continue; }
    if (!proprietaires.has(c)) {
      proprietaires.set(c, new Set(db.getCollection(c).find({}, { _id: 1 }).toArray().map(d => idTexte(d._id))));
    }
    // Fichier.Proprietaire.id est rangé sous _id par Spring Data
    const pid = f.proprietaire._id !== undefined ? f.proprietaire._id : f.proprietaire.id;
    if (!proprietaires.get(c).has(idTexte(pid))) sansProprietaire++;
  }
  ligne('fichiersSansProprietaire (attendu 0)', sansProprietaire);
  ligne('fichiersSansContenu (attendu 0)', fichiers.filter(f => !depots.has(String(f.stockageRef))).length);
}

// 3. Morceaux GridFS rattachés à un dépôt ; dépôts sans métadonnée
{
  const filesIds = existe('fs.chunks') ? db.getCollection('fs.chunks').distinct('files_id').map(idTexte) : [];
  ligne('morceauxOrphelins (attendu 0)', filesIds.filter(i => !depots.has(i)).length);
  // Après un démarrage interrompu, des dépôts sans métadonnée sont normaux : le job hebdomadaire
  // les retire après 7 jours (OrphelinsFichiersJob).
  ligne('depotsSansMetadonnee [info]', [...depots].filter(i => !refs.has(i)).length);
}

// 4. Empreinte recalculée sur le contenu GridFS, morceau par morceau
{
  let divergentes = 0;
  for (const f of fichiers) {
    if (!depots.has(String(f.stockageRef))) continue;
    const h = crypto.createHash('sha256');
    let taille = 0;
    const filesId = ObjectId.isValid(String(f.stockageRef)) ? new ObjectId(String(f.stockageRef)) : f.stockageRef;
    db.getCollection('fs.chunks').find({ files_id: filesId }).sort({ n: 1 }).batchSize(4).forEach(m => {
      const o = octetsDe(m.data);
      h.update(o);
      taille += o.length;
    });
    if (h.digest('hex') !== f.sha256 || taille !== Number(f.taille)) divergentes++;
  }
  ligne('empreinteContenuDivergente (attendu 0)', divergentes);
}

// 5. Copies d'échec : chaque élément a été copié (sinon renvoyer ce nombre, voir l'annexe 1i)
const cas = existe('rapprochements') ? db.rapprochements.find({ nature: 'FICHIER_A_VERIFIER' },
  { motif: 1, statut: 1, collectionObjet: 1 }).toArray() : [];
ligne('casEchecCopieOuverts (attendu 0)', cas.filter(c => c.motif === 'ECHEC_COPIE' && c.statut === 'A_TRAITER').length);

// 6. Fichiers repris et cas ouverts, égaux au rapport à blanc
{
  const repris = fichiers.filter(f => f.origine === ORIGINE && f.statut !== 'REMPLACE');
  // Un fichier repris puis remplacé à l'écran passe en REMPLACE : jouer ces contrôles avant la reprise de l'activité.
  ligne('fichiersRepris [0055 fichiersCopies]', repris.length);
  ligne('moRepris [0055 moCopies]', Math.ceil(repris.reduce((s, f) => s + Number(f.taille || 0), 0) / MO));
  for (const e of EMPLACEMENTS) {
    const ceux = repris.filter(f => codeDe(f.proprietaire && f.proprietaire.type, f.emplacement) === e.code);
    ligne(`${cle('repris', e.code)} [0055 ${cle('copies', e.code)}]`, ceux.length);
    ligne(`${cle('koRepris', e.code)} [0055 ${cle('ko', e.code)}]`,
      ceux.reduce((s, f) => s + Math.ceil(Number(f.taille || 0) / 1024), 0));
  }
  const casFichiers = cas.filter(c => c.collectionObjet === 'fichiers');
  ligne('fichiersAVerifier [avant fichiersAVerifier]', casFichiers.length);
  for (const m of ['TYPE_INCONNU', 'TYPE_NON_ADMIS', 'TYPE_DIVERGENT', 'TROP_VOLUMINEUX']) {
    ligne(`${cle('cas', m)} [avant ${cle('cas', m)}]`, casFichiers.filter(c => c.motif === m).length);
  }
  ligne('fichiersRetires [info]', fichiers.filter(f => f.statut === 'RETIRE').length);
}

// 7. Tailles occupées (collStats), en Mo : à comparer à l'espace libre annoncé par le rapport à blanc
for (const c of ['fichiers', 'fs.files', 'fs.chunks', ...new Set(EMPLACEMENTS.map(e => e.collection))]) {
  if (!existe(c)) continue;
  const s = db.getCollection(c).stats();
  const mo = v => (Math.round((v || 0) / MO * 10) / 10).toFixed(1);
  print(`collStats ${c} : donnees ${mo(s.size)} Mo, stockage ${mo(s.storageSize)} Mo, `
    + `index ${mo(s.totalIndexSize)} Mo, documents ${s.count || 0}`);
}
{
  const s = db.stats(MO);
  if (typeof s.fsTotalSize === 'number' && typeof s.fsUsedSize === 'number') {
    ligne('espaceLibreMo [info]', Math.floor(s.fsTotalSize - s.fsUsedSize));
  }
}
print('Fin des contrôles 1i (lecture seule, aucun nom de fichier, aucun contenu, aucun identifiant).');

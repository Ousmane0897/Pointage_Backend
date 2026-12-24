// Rapport à blanc de la migration du lot 1 / 1i — LECTURE SEULE (annexe 1i de basculement-v3.md).
//
// À jouer par le prestataire sur la base de production AVANT le basculement de la V3, après le
// rapport à blanc 1f, puis à renvoyer à l'équipe de développement :
//
//   mongosh "<URI>" --quiet --file ops/mongo/rapport-a-blanc-1i.js > ~/sauvegardes/rapport-a-blanc-1i.txt
//
// Simule, sans rien écrire, la migration 0055 (reprise des fichiers dans GridFS, phase 1) : nombre de
// fichiers et volume par emplacement, lots, cas « Fichiers à vérifier » prévus, puis une estimation de
// la durée du premier démarrage de la V3, l'espace disque et la taille des sauvegardes à prévoir.
// Affiche seulement des comptages : aucun nom de fichier, aucun contenu, aucun identifiant.
//
// Lignes au format « [section] clé : nombre », reprises telles quelles par RapportABlanc1iScriptIT.
// Les lignes « [0055] » portent les clés du rapport de la migration (migration_rapports) ; les lignes
// « [avant] » sont des références que controles-apres-1i.js doit retrouver.
//
// Le script lit chaque fichier une fois (un document à la fois) : sa durée donne la vitesse de lecture
// de la base, qui sert à l'estimation. Sur une base de plusieurs Go, compter quelques minutes.
//
// Limites connues :
// - le type est reconnu ici par les premiers octets (PDF, JPEG, PNG, WEBP, GIF, ZIP) ; la migration
//   utilise Tika, qui connaît plus de signatures. Les lignes motifTypeInconnu et motifTypeNonAdmis
//   peuvent donc se répartir autrement (leur somme ne change pas), et motifTypeDivergent peut
//   augmenter du nombre de fichiers « inconnus » ici. Les nombres de fichiers, de lots et le volume
//   sont exacts ;
// - un élément qui a déjà un fichierId (base déjà migrée) est compté dejaCopies sans autre contrôle.

const collections = new Set(db.getCollectionNames());
const existe = c => collections.has(c);
const resultat = (section, cle, n) => print(`[${section}] ${cle} : ${n}`);
const MO = 1024 * 1024;
const NOMBRE_MAX_LOT = 100;                 // FichiersGridFsMigration.NOMBRE_MAX_LOT
const VOLUME_MAX_LOT = 50 * MO;             // FichiersGridFsMigration.VOLUME_MAX_LOT_MO
const MIGRATION = '0055';

// RapportMigration.Contenu.cle(prefixe, suffixe) : lus + DOSSIER_PHOTO → lusDossierPhoto
const cle = (prefixe, suffixe) => prefixe + suffixe.split(/[_\s.-]+/).filter(m => m)
  .map(m => m.charAt(0).toUpperCase() + m.slice(1).toLowerCase()).join('');

// --- Emplacements (identiques à FichiersGridFsMigration.EMPLACEMENTS) -----------------------------
// forme : RACINE, SOUS_DOCUMENT (conteneur.champ), TABLEAU (conteneur[i].champ), DATA_URL (texte base64)
const PDF = 'application/pdf', JPEG = 'image/jpeg', PNG = 'image/png', WEBP = 'image/webp';
const IMAGES = [JPEG, PNG, WEBP], PDF_SEUL = [PDF], PDF_ET_IMAGES = [PDF, JPEG, PNG, WEBP];
const EMPLACEMENTS = [
  { code: 'DOSSIER_PHOTO', collection: 'dossiers_employes', forme: 'RACINE', octets: 'photo', fichierId: 'photoFichierId', type: null, admis: IMAGES },
  { code: 'CONTRAT_FICHIER', collection: 'contrats', forme: 'RACINE', octets: 'fichierContrat', fichierId: 'fichierContratFichierId', type: 'fichierContratMimeType', admis: PDF_SEUL },
  { code: 'DOCUMENT_RH', collection: 'documents_employes', forme: 'RACINE', octets: 'fichier', fichierId: 'fichierId', type: 'typeMime', admis: PDF_ET_IMAGES },
  { code: 'ABSENCE_JUSTIFICATIF', collection: 'rh_absences', forme: 'SOUS_DOCUMENT', conteneur: 'pieceJustificative', octets: 'data', fichierId: 'fichierId', type: 'mimeType', admis: PDF_ET_IMAGES },
  { code: 'SANCTION_PIECE', collection: 'sanctions', forme: 'TABLEAU', conteneur: 'piecesJointes', octets: 'contenu', fichierId: 'fichierId', type: 'mimeType', admis: PDF_ET_IMAGES },
  { code: 'ARTICLE_PHOTO', collection: 'articles', forme: 'RACINE', octets: 'photo', fichierId: 'photoFichierId', type: 'photoMimeType', admis: IMAGES },
  { code: 'ARTICLE_FICHE_TECHNIQUE', collection: 'articles', forme: 'RACINE', octets: 'ficheTechnique', fichierId: 'ficheTechniqueFichierId', type: 'ficheTechniqueMimeType', admis: PDF_SEUL },
  { code: 'MATIERE_PREMIERE_FDS', collection: 'production_chimie_matieres_premieres', forme: 'RACINE', octets: 'ficheSecurite', fichierId: 'ficheSecuriteFichierId', type: 'ficheSecuriteMimeType', admis: PDF_SEUL },
  { code: 'CONTROLE_CHIMIE_PHOTO', collection: 'production_chimie_controles_qualite', forme: 'TABLEAU', conteneur: 'photos', octets: 'contenu', fichierId: 'fichierId', type: 'mimeType', admis: IMAGES },
  { code: 'CONTROLE_TERRAIN_PHOTO', collection: 'terrain_controles', forme: 'TABLEAU', conteneur: 'photos', octets: 'contenu', fichierId: 'fichierId', type: 'mimeType', admis: IMAGES },
  { code: 'INTERVENTION_PHOTO', collection: 'terrain_interventions', forme: 'TABLEAU', conteneur: 'photos', octets: 'contenu', fichierId: 'fichierId', type: 'mimeType', admis: IMAGES },
  { code: 'INTERVENTION_SIGNATURE', collection: 'terrain_interventions', forme: 'DATA_URL', conteneur: 'signatureClient', octets: 'dataUrl', fichierId: 'fichierId', type: null, admis: [PNG, JPEG] },
  { code: 'SITE_CAHIER_DES_CHARGES', collection: 'sites_clients', forme: 'RACINE', octets: 'cahierDesChargesFichier', fichierId: 'cahierDesChargesFichierId', type: 'cahierDesChargesMimeType', admis: PDF_SEUL },
];

// --- Octets, type annoncé, type reconnu ------------------------------------------------------------
const estBinaire = v => v !== null && typeof v === 'object' && v._bsontype === 'Binary';
function octetsDe(b) {
  const tampon = b.buffer;
  return (typeof b.position === 'number' && b.position < tampon.length) ? tampon.subarray(0, b.position) : tampon;
}
// DataUrl.decoder : après la virgule, Base64 strict ; null si vide ou illisible
function decoderDataUrl(s) {
  if (typeof s !== 'string' || !s.trim()) return null;
  const v = s.indexOf(',');
  const b64 = (v >= 0 ? s.substring(v + 1) : s).trim();
  if (!/^[A-Za-z0-9+/]*={0,2}$/.test(b64) || b64.length % 4 === 1) return null;
  const o = Buffer.from(b64, 'base64');
  return o.length === 0 ? null : o;
}
// DataUrl.type
function typeDataUrl(s) {
  const v = typeof s === 'string' ? s.indexOf(',') : -1;
  return typeof s === 'string' && s.startsWith('data:') && v > 5 ? s.substring(5, v).split(';')[0] : null;
}
// DetectionType.normaliser
const EQUIVALENTS = { 'image/jpg': JPEG, 'image/pjpeg': JPEG, 'image/x-png': PNG, 'application/x-pdf': PDF };
function normaliser(t) {
  if (typeof t !== 'string' || !t.trim()) return null;
  t = t.trim().toLowerCase();
  const pv = t.indexOf(';');
  if (pv >= 0) t = t.substring(0, pv).trim();
  return EQUIVALENTS[t] || t;
}
const commence = (o, sig, depuis) => sig.every((x, i) => o[(depuis || 0) + i] === x);
const ascii = s => Array.from(s).map(c => c.charCodeAt(0));
function reconnaitre(o) {
  if (commence(o, ascii('%PDF-'))) return PDF;
  if (commence(o, [0xFF, 0xD8, 0xFF])) return JPEG;
  if (commence(o, [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A])) return PNG;
  if (commence(o, ascii('RIFF')) && commence(o, ascii('WEBP'), 8)) return WEBP;
  if (commence(o, ascii('GIF87a')) || commence(o, ascii('GIF89a'))) return 'image/gif';
  if (commence(o, [0x50, 0x4B, 0x03, 0x04])) return 'application/zip';
  return null; // inconnu ici (voir les limites en tête)
}

// --- Taille maximale : paramètre daté fichiers.tailleMaxMo à aujourd'hui, 10 par défaut -------------
function tailleMaxMo() {
  if (!existe('parametres')) return 10;
  const aujourdhui = new Date();
  const v = db.parametres.find({ cle: 'fichiers.tailleMaxMo', annulee: { $ne: true }, dateEffet: { $lte: aujourdhui } })
    .sort({ dateEffet: -1 }).limit(1).toArray()[0];
  const n = v ? Number(v.valeur) : NaN;
  return Number.isFinite(n) && n > 0 ? n : 10;
}
const TAILLE_MAX = tailleMaxMo() * MO;

// --- Simulation --------------------------------------------------------------------------------
const n = new Map();
const plus = (k, v) => n.set(k, (n.get(k) || 0) + (v === undefined ? 1 : v));
let fichiers = 0, octetsTotal = 0, lots = 0, plusGros = 0, aVerifier = 0;
const casParMotif = new Map();
const debut = Date.now();

for (const e of EMPLACEMENTS) {
  if (!existe(e.collection)) continue;
  // Lot courant : bornes calculées sur la taille recensée, comme la migration
  let tailleLot = 0, volumeLot = 0, lotCopie = false;
  const fermerLot = () => { if (lotCopie) lots++; tailleLot = 0; volumeLot = 0; lotCopie = false; };
  const element = (valeur, fichierId, typeAnnonce) => {
    plus(cle('lus', e.code));
    let taille, contenu;
    if (e.forme === 'DATA_URL') {
      taille = typeof valeur === 'string' ? Math.floor(Buffer.byteLength(valeur, 'utf8') * 3 / 4) : 0;
    } else {
      contenu = estBinaire(valeur) ? octetsDe(valeur) : null;
      taille = contenu ? contenu.length : 0;
    }
    if (taille <= 0) { plus(cle('vides', e.code)); return; }
    if (typeof fichierId === 'string' && fichierId.trim() || (fichierId && fichierId._bsontype === 'ObjectId')) {
      plus(cle('dejaCopies', e.code));
      return;
    }
    if (tailleLot > 0 && (tailleLot >= NOMBRE_MAX_LOT || volumeLot + taille > VOLUME_MAX_LOT)) fermerLot();
    tailleLot++;
    volumeLot += taille;
    if (e.forme === 'DATA_URL') {
      contenu = decoderDataUrl(valeur);
      if (!contenu) { plus(cle('illisibles', e.code)); return; }
      typeAnnonce = typeDataUrl(valeur);
    }
    lotCopie = true;
    const t = contenu.length;
    fichiers++;
    octetsTotal += t;
    plusGros = Math.max(plusGros, t);
    plus(cle('copies', e.code));
    plus(cle('ko', e.code), Math.ceil(t / 1024));
    // FichiersGridFsMigration.motifs : un cas par fichier, sur le premier motif
    const reconnu = reconnaitre(contenu);
    const declare = normaliser(typeAnnonce);
    const motifs = [];
    if (!reconnu) motifs.push('TYPE_INCONNU');
    else if (!e.admis.includes(reconnu)) motifs.push('TYPE_NON_ADMIS');
    if (reconnu && declare && declare !== 'application/octet-stream' && declare !== reconnu) motifs.push('TYPE_DIVERGENT');
    if (t > TAILLE_MAX) motifs.push('TROP_VOLUMINEUX');
    motifs.forEach(m => plus(cle('motif', m)));
    if (motifs.length) {
      aVerifier++;
      casParMotif.set(motifs[0], (casParMotif.get(motifs[0]) || 0) + 1);
    }
  };

  const champ = e.forme === 'RACINE' ? e.octets : `${e.conteneur}.${e.octets}`;
  const filtre = { [champ]: { $type: e.forme === 'DATA_URL' ? 'string' : 'binData' } };
  const projection = e.forme === 'RACINE' ? { [e.octets]: 1, [e.fichierId]: 1, ...(e.type ? { [e.type]: 1 } : {}) }
    : { [e.conteneur]: 1 };
  // Un document à la fois : la mémoire du shell ne tient qu'un contenu
  db.getCollection(e.collection).find(filtre, projection).batchSize(1).forEach(d => {
    if (e.forme === 'RACINE') {
      element(d[e.octets], d[e.fichierId], e.type ? d[e.type] : null);
    } else if (e.forme === 'SOUS_DOCUMENT' || e.forme === 'DATA_URL') {
      const c = d[e.conteneur] || {};
      element(c[e.octets], c[e.fichierId], e.type ? c[e.type] : null);
    } else {
      // Tableau : chaque élément est recensé (un élément sans contenu compte « vide »)
      (Array.isArray(d[e.conteneur]) ? d[e.conteneur] : []).forEach(p => {
        const x = p && typeof p === 'object' ? p : {};
        element(x[e.octets], x[e.fichierId], e.type ? x[e.type] : null);
      });
    }
  });
  fermerLot();
}
const lectureSecondes = (Date.now() - debut) / 1000;

for (const e of EMPLACEMENTS) {
  for (const p of ['lus', 'vides', 'illisibles', 'dejaCopies', 'copies', 'ko']) {
    resultat(MIGRATION, cle(p, e.code), n.get(cle(p, e.code)) || 0);
  }
}
for (const m of ['TYPE_INCONNU', 'TYPE_NON_ADMIS', 'TYPE_DIVERGENT', 'TROP_VOLUMINEUX']) {
  resultat(MIGRATION, cle('motif', m), n.get(cle('motif', m)) || 0);
}
resultat(MIGRATION, 'lots', lots);
resultat(MIGRATION, 'fichiersCopies', fichiers);
resultat(MIGRATION, 'moCopies', Math.ceil(octetsTotal / MO));
resultat(MIGRATION, 'echecsCopie', 0);

// Cas « Fichiers à vérifier » ouverts par la migration (un par fichier, sur son premier motif)
resultat('avant', 'fichiersAVerifier', aVerifier);
for (const m of ['TYPE_INCONNU', 'TYPE_NON_ADMIS', 'TYPE_DIVERGENT', 'TROP_VOLUMINEUX']) {
  resultat('avant', cle('cas', m), casParMotif.get(m) || 0);
}
resultat('avant', 'tailleMaxMo', TAILLE_MAX / MO);
resultat('avant', 'plusGrosFichierKo', Math.ceil(plusGros / 1024));

// --- Estimation de la durée de la 0055 (au premier démarrage de la V3) ----------------------------
// La migration lit chaque fichier (comme ce script), calcule son empreinte, l'écrit dans GridFS par
// morceaux de 255 Ko (écriture journalisée, majorité), puis écrit sa métadonnée dans une transaction
// par lot. Ordre de grandeur retenu : 4 fois la lecture mesurée ici, sans descendre sous 10 Mo/s,
// plus 20 ms par fichier et 50 ms par lot. Fourchette haute : le double.
const lectureMesuree = Math.max(lectureSecondes, 0.001);
const parVolume = Math.max(4 * lectureMesuree, octetsTotal / (10 * MO));
const estimation = Math.ceil(parVolume + fichiers * 0.02 + lots * 0.05);
resultat('estimation', 'lectureSecondes', Math.ceil(lectureSecondes));
resultat('estimation', 'lectureMoParSeconde', Math.floor(octetsTotal / MO / lectureMesuree));
resultat('estimation', 'dureeSecondes', estimation);
resultat('estimation', 'dureeHauteSecondes', 2 * estimation);
resultat('estimation', 'dureeHauteMinutes', Math.ceil(2 * estimation / 60));

// --- Espace disque et sauvegardes ----------------------------------------------------------------
// La phase 1 garde les anciens octets : le volume des fichiers est présent deux fois (documents et
// GridFS) jusqu'à la phase 2. Marge de 10 % pour les morceaux, les métadonnées et leurs index.
const stats = db.stats(MO);
const supplementMo = Math.ceil(octetsTotal * 1.1 / MO);
resultat('disque', 'donneesMo', Math.ceil(stats.dataSize || 0));
resultat('disque', 'stockageMo', Math.ceil((stats.storageSize || 0) + (stats.indexSize || 0)));
resultat('disque', 'espaceSupplementaireMo', supplementMo);
if (typeof stats.fsTotalSize === 'number' && typeof stats.fsUsedSize === 'number') {
  resultat('disque', 'espaceLibreMo', Math.floor(stats.fsTotalSize - stats.fsUsedSize));
}
// Une sauvegarde mongodump contient les données non compressées : elle grossit d'autant
resultat('sauvegarde', 'tailleActuelleEstimeeMo', Math.ceil(stats.dataSize || 0));
resultat('sauvegarde', 'tailleApresPhase1EstimeeMo', Math.ceil(stats.dataSize || 0) + Math.ceil(octetsTotal / MO));
print('Fin du rapport à blanc 1i (lecture seule, aucun nom de fichier, aucun contenu, aucun identifiant).');

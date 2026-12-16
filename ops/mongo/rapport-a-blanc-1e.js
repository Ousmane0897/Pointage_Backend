// Rapport à blanc des migrations du lot 1 / 1e — LECTURE SEULE (annexe 1e de basculement-v3.md).
//
// À jouer par le prestataire sur la base de production AVANT le basculement de la V3, après les
// rapports à blanc 1d et 1d-2, puis à renvoyer à l'équipe de développement :
//
//   mongosh "<URI>" --quiet --file ops/mongo/rapport-a-blanc-1e.js > ~/sauvegardes/rapport-a-blanc-1e.txt
//
// Simule, sans rien écrire et sans fichier de décisions, les règles des migrations 0039 (renommage
// stockv2_produits → articles), 0040 (familles), 0041 (ancien catalogue produits), 0043 (matières
// premières), 0044 (produits phyto), 0045 (parc matériel) et 0046 (magasins de départ), dans
// l'ordre du basculement : un article créé par une migration est vu par les suivantes. Affiche
// seulement des comptages et des motifs : aucun code, libellé ni identifiant.
//
// Lignes au format « [migration] clé : nombre », reprises telles quelles par RapportABlanc1eScriptIT.
// Les lignes « [avant] » sont des références que controles-apres-1e.js doit retrouver à l'identique.

const collections = new Set(db.getCollectionNames());
const existe = c => collections.has(c);
const docs = (c, filtre) => existe(c) ? db.getCollection(c).find(filtre || {}).toArray() : [];
const resultat = (migration, cle, n) => print(`[${migration}] ${cle} : ${n}`);
const idTexte = v => (v && v._bsontype === 'ObjectId') ? v.toHexString() : String(v);
const estTexte = v => typeof v === 'string';

// --- Normalisation (identique à migrations/rapprochement/Normalisation.java) ---------------------
function texte(v) {
  if (v === null || v === undefined) return '';
  return String(v).normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase()
    .replace(/œ/g, 'oe').replace(/æ/g, 'ae').replace(/[^a-z0-9]+/g, ' ').trim();
}
// RapportMigration.Contenu.cle(prefixe, suffixe) : famillePosee + MATIERES_PREMIERES → famillePoseeMatieresPremieres
const cle = (prefixe, suffixe) => prefixe + suffixe.split(/[_\s.-]+/).filter(m => m)
  .map(m => m.charAt(0).toUpperCase() + m.slice(1).toLowerCase()).join('');

// Index des articles (code et libellé normalisés), partagé par les migrations qui créent des articles
function index(articles) {
  const parId = new Map(), parCode = new Map(), parLibelle = new Map();
  const ajouter = a => {
    parId.set(idTexte(a._id), a);
    const c = texte(a.code), l = texte(a.libelle);
    if (c) { if (!parCode.has(c)) parCode.set(c, []); parCode.get(c).push(a); }
    if (l) { if (!parLibelle.has(l)) parLibelle.set(l, []); parLibelle.get(l).push(a); }
  };
  articles.forEach(ajouter);
  return { parId, parCode, parLibelle, ajouter };
}
let nouveaux = 0;
const nouvelArticle = (code, libelle, famille, unite) => ({ _id: 'simule-' + (++nouveaux), code, libelle, famille, unite });

// --- 0039 : stockv2_produits renommée articles ---------------------------------------------------
const source = existe('articles') ? 'articles' : 'stockv2_produits';
const articles = docs(source);
resultat('0039', 'articlesLus', articles.length);

// --- Références inchangées par la reprise (contrôles après) --------------------------------------
{
  const prix = new Map(articles.map(a => [idTexte(a._id), a.prixUnitaire || 0]));
  const quantites = new Map();
  docs('stockv2_etats_stock').forEach(s => {
    const p = idTexte(s.produitId);
    quantites.set(p, (quantites.get(p) || 0) + (s.quantite || 0));
  });
  let valeur = 0;
  quantites.forEach((q, p) => { if (q !== 0 && prix.has(p)) valeur += Math.round(q * prix.get(p)); });
  resultat('avant', 'valeurStock', valeur);
  const solde = docs('production_chimie_matieres_premieres').reduce((s, m) => s + (m.quantiteEnStock || 0), 0);
  resultat('avant', 'soldeChimieMilliemes', Math.round(solde * 1000));
}

// --- 0040 : familles ------------------------------------------------------------------------------
{
  const parType = { MATIERE_PREMIERE: 'MATIERES_PREMIERES', PRODUIT_FINI: 'PRODUITS_FINIS', CONSOMMABLE: 'CONSOMMABLES',
    EPI: 'EPI_TENUES', MATERIEL: 'MATERIEL' };
  const motsCles = [['MATERIEL', ['monobrosse', 'autolaveuse', 'aspirateur', 'nettoyeur', 'karcher', 'tondeuse',
    'debroussailleuse', 'escabeau', 'echelle', 'chariot']],
  ['EMBALLAGES', ['bidon', 'flacon', 'etiquette', 'bouchon', 'emballage', 'jerrican', 'sachet', 'fut', 'seau vide',
    'bouteille vide']]];
  const proposee = libelle => {
    const n = texte(libelle);
    if (!n) return null;
    const entoure = ' ' + n + ' ';
    for (const [famille, mots] of motsCles) if (mots.some(m => entoure.includes(' ' + m + ' '))) return famille;
    return null;
  };
  const n = new Map();
  const plus = k => n.set(k, (n.get(k) || 0) + 1);
  articles.forEach(a => {
    if (a.famille === null || a.famille === undefined) {
      const cible = a.typeProduit ? parType[a.typeProduit] : undefined;
      if (!cible) { plus('TYPE_INCONNU'); return; }
      a.famille = cible;
      plus(cle('famillePosee', cible));
    }
    const p = proposee(a.libelle);
    if (p && p !== a.famille) plus('RECLASSEMENT_PROPOSE');
  });
  ['famillePoseeMatieresPremieres', 'famillePoseeProduitsFinis', 'famillePoseeConsommables', 'famillePoseeEpiTenues',
    'famillePoseeMateriel', 'TYPE_INCONNU', 'RECLASSEMENT_PROPOSE'].forEach(k => resultat('0040', k, n.get(k) || 0));
}

// --- 0041 : ancien catalogue produits → idsHistoriques ---------------------------------------------
{
  const idx = index(articles);
  const n = { lus: 0, liesParCode: 0, liesParLibelle: 0, ARTICLE_LEGACY_ORPHELIN: 0, ARTICLE_LEGACY_AMBIGU: 0 };
  const historiques = new Set();
  articles.forEach(a => (a.idsHistoriques || []).forEach(h => historiques.add(String(h))));
  docs(existe('produits') ? 'produits' : 'archive_produits').forEach(p => {
    n.lus++;
    if (historiques.has('produits:' + idTexte(p._id))) return;
    const code = texte(p.codeProduit), nom = texte(p.nomProduit);
    const parCode = code ? (idx.parCode.get(code) || []) : [];
    let candidats = parCode.length ? parCode : (nom ? (idx.parLibelle.get(nom) || []) : []);
    if (!code && !nom) candidats = [];
    if (candidats.length === 1) n[parCode.length ? 'liesParCode' : 'liesParLibelle']++;
    else n[candidats.length ? 'ARTICLE_LEGACY_AMBIGU' : 'ARTICLE_LEGACY_ORPHELIN']++;
  });
  Object.entries(n).forEach(([k, v]) => resultat('0041', k, v));
}

// --- 0043 : matières premières → articleId ----------------------------------------------------------
{
  const familles = ['MATIERES_PREMIERES', 'EMBALLAGES'];
  const idx = index(articles);
  const lies = new Set();
  const matieres = docs('production_chimie_matieres_premieres');
  matieres.filter(m => estTexte(m.articleId)).forEach(m => lies.add(m.articleId));
  const n = { lues: 0, liesParCode: 0, liesParLibelle: 0, crees: 0, uniteParDefaut: 0,
    UNITE_DIVERGENTE: 0, CONFLIT_CODE: 0, ARTICLE_AMBIGU: 0 };
  const valeur = (m, champ) => {
    const v = champ in m ? m[champ] : m[champ + 'Origine'];
    return v === null || v === undefined ? null : String(v);
  };
  matieres.filter(m => !estTexte(m.articleId)).forEach(m => {
    n.lues++;
    const code = valeur(m, 'code'), nom = valeur(m, 'nom'), unite = valeur(m, 'unite');
    const parCode = texte(code) ? (idx.parCode.get(texte(code)) || []) : [];
    const parLibelle = texte(nom) ? (idx.parLibelle.get(texte(nom)) || []) : [];
    const candidats = parCode.length ? parCode : parLibelle;
    if (!candidats.length) {
      const codeArticle = !code || !code.trim() || idx.parCode.has(texte(code)) ? 'MP-' + idTexte(m._id) : code.trim();
      if (unite === null) n.uniteParDefaut++;
      const a = nouvelArticle(codeArticle, !nom || !nom.trim() ? codeArticle : nom.trim(), 'MATIERES_PREMIERES',
        unite === null ? 'PIECE' : unite);
      idx.ajouter(a); articles.push(a); lies.add(idTexte(a._id));
      n.crees++;
      return;
    }
    if (candidats.length > 1) { n.ARTICLE_AMBIGU++; return; }
    const a = candidats[0];
    const libelleAilleurs = parCode.length > 0 && parLibelle.length > 0 && !parLibelle.includes(a);
    if (libelleAilleurs || !familles.includes(a.famille) || lies.has(idTexte(a._id))) { n.CONFLIT_CODE++; return; }
    if (unite === null || unite !== a.unite) { n.UNITE_DIVERGENTE++; return; }
    lies.add(idTexte(a._id));
    n[parCode.length ? 'liesParCode' : 'liesParLibelle']++;
  });
  Object.entries(n).forEach(([k, v]) => resultat('0043', k, v));
  resultat('0043', 'enAttente', n.UNITE_DIVERGENTE + n.CONFLIT_CODE + n.ARTICLE_AMBIGU);
}

// --- 0044 : produits phyto → articleId --------------------------------------------------------------
{
  const idx = index(articles);
  const lies = new Set();
  const produits = docs('produits_phyto');
  produits.filter(p => estTexte(p.articleId)).forEach(p => lies.add(p.articleId));
  const n = { lus: 0, liesParLibelle: 0, crees: 0, CONFLIT_CODE: 0, ARTICLE_AMBIGU: 0 };
  const codeCreation = p => {
    const h = p.numeroHomologation === null || p.numeroHomologation === undefined ? ''
      : String(p.numeroHomologation).trim().toUpperCase().replace(/[^A-Z0-9]+/g, '-').replace(/(^-+|-+$)/g, '');
    return 'PHY-' + (h || idTexte(p._id));
  };
  produits.filter(p => !estTexte(p.articleId)).forEach(p => {
    n.lus++;
    const nom = 'nomCommercial' in p ? p.nomCommercial : p.nomCommercialOrigine;
    const candidats = texte(nom) ? (idx.parLibelle.get(texte(nom)) || []) : [];
    if (candidats.length > 1) { n.ARTICLE_AMBIGU++; return; }
    if (candidats.length === 1) {
      const a = candidats[0];
      if (a.famille !== 'CONSOMMABLES' || lies.has(idTexte(a._id))) { n.CONFLIT_CODE++; return; }
      lies.add(idTexte(a._id));
      n.liesParLibelle++;
      return;
    }
    const code = codeCreation(p);
    if (idx.parCode.has(texte(code))) { n.CONFLIT_CODE++; return; }
    const a = nouvelArticle(code, !nom || !String(nom).trim() ? code : String(nom).trim(), 'CONSOMMABLES', 'L');
    idx.ajouter(a); articles.push(a); lies.add(idTexte(a._id));
    n.crees++;
  });
  Object.entries(n).forEach(([k, v]) => resultat('0044', k, v));
  resultat('0044', 'UNITE_A_CONFIRMER', n.crees);
  resultat('0044', 'enAttente', n.CONFLIT_CODE + n.ARTICLE_AMBIGU);
}

// --- 0045 : parc matériel, regroupement proposé, rien d'automatique ---------------------------------
{
  const groupes = new Set();
  let unites = 0;
  docs('terrain_materiel').filter(u => !estTexte(u.articleId)).forEach(u => {
    groupes.add((u.type === null || u.type === undefined ? 'SANS_TYPE' : u.type) + '|' + texte(u.nom));
    unites++;
  });
  resultat('0045', 'groupes', groupes.size);
  resultat('0045', 'unitesSansArticle', unites);
  resultat('0045', 'MATERIEL_A_REGROUPER', groupes.size);
}

// --- 0046 : magasins de départ ------------------------------------------------------------------------
{
  const presents = new Set(docs('magasins').map(m => m.code));
  resultat('0046', 'magasinsCrees', ['MAG-CENTRAL', 'MAG-ATELIER'].filter(c => !presents.has(c)).length);
}
print('Fin du rapport à blanc 1e (lecture seule, aucun code ni libellé affiché).');

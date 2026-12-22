// Rapport à blanc des migrations du lot 1 / 1f — LECTURE SEULE (annexe 1f de basculement-v3.md).
//
// À jouer par le prestataire sur la base de production AVANT le basculement de la V3, après le
// rapport à blanc 1e, puis à renvoyer à l'équipe de développement :
//
//   mongosh "<URI>" --quiet --file ops/mongo/rapport-a-blanc-1f.js > ~/sauvegardes/rapport-a-blanc-1f.txt
//
// Simule, sans rien écrire et sans fichier de décisions, les règles des migrations 0049 (reprise des
// clients), 0050 (reprise des fournisseurs), 0051 (grille des salaires datée), 0052 (champs de paie
// des grilles, à trancher) et 0053 (mode de paiement des employés), dans l'ordre du basculement.
// Affiche seulement des comptages et des motifs : aucune raison sociale, aucun RIB, aucun numéro,
// aucun identifiant.
//
// Lignes au format « [migration] clé : nombre », reprises telles quelles par RapportABlanc1fScriptIT.
// Les lignes « [avant] » sont des références que controles-apres-1f.js doit retrouver à l'identique.
//
// Limite connue : une matière première ou un produit phyto encore sans article (avant les migrations
// 1e, donc en production) n'est rattaché à son article qu'au basculement ; ces extensions sont
// comptées à part ([0050] extensionsSansArticle). Leur fournisseur crée bien sa fiche (fichesCreees
// est exact), mais les lignes lusArticles, rattachesArticles et fournisseurRepris* augmenteront au
// plus de ce nombre.

const collections = new Set(db.getCollectionNames());
const existe = c => collections.has(c);
const docs = (c, filtre) => existe(c) ? db.getCollection(c).find(filtre || {}).toArray() : [];
const resultat = (migration, cle, n) => print(`[${migration}] ${cle} : ${n}`);
const idTexte = v => (v && v._bsontype === 'ObjectId') ? v.toHexString() : String(v);
const estTexte = v => typeof v === 'string';
const nonVide = v => estTexte(v) && v.trim() ? v.trim() : null;

// --- Normalisation (identique à migrations/rapprochement/Normalisation.java) ---------------------
function texte(v) {
  if (v === null || v === undefined) return '';
  return String(v).normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase()
    .replace(/œ/g, 'oe').replace(/æ/g, 'ae').replace(/[^a-z0-9]+/g, ' ').trim();
}
// RapportMigration.Contenu.cle(prefixe, suffixe) : lus + bons_sortie → lusBonsSortie
const cle = (prefixe, suffixe) => prefixe + suffixe.split(/[_\s.-]+/).filter(m => m)
  .map(m => m.charAt(0).toUpperCase() + m.slice(1).toLowerCase()).join('');
const lireChemin = (d, chemin) => {
  let v = d;
  for (const p of chemin.split('.')) { if (v === null || typeof v !== 'object') return null; v = v[p]; }
  return estTexte(v) ? v : null;
};
const compteur = () => {
  const n = new Map();
  return { plus: (k, v) => n.set(k, (n.get(k) || 0) + (v === undefined ? 1 : v)), get: k => n.get(k) || 0 };
};

// --- Fiches proches (identique à RepriseTiers.proches) --------------------------------------------
function levenshtein(a, b) {
  let prec = Array.from({ length: b.length + 1 }, (_, j) => j);
  for (let i = 1; i <= a.length; i++) {
    const cour = [i];
    for (let j = 1; j <= b.length; j++) {
      cour[j] = Math.min(cour[j - 1] + 1, prec[j] + 1, prec[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
    }
    prec = cour;
  }
  return prec[b.length];
}
function proches(a, b) {
  if (!a || !b || a === b) return false;
  const court = a.length <= b.length ? a : b, long = a.length <= b.length ? b : a;
  if (court.length < 4) return false;
  if ((' ' + long + ' ').includes(' ' + court + ' ')) return true;
  return long.length - court.length <= 2 && levenshtein(a, b) <= 2;
}
const casTraite = (nature, collection, objetId) => existe('rapprochements')
  && db.rapprochements.countDocuments({ nature, collectionObjet: collection, objetId, statut: 'TRAITE' }) > 0;

// --- Moteur de reprise (identique à RepriseTiers.executer, sans décision) --------------------------
// memoire : documents déjà lus et modifiés par une étape précédente de la simulation.
function reprise(cfg, memoire) {
  const n = compteur();
  const lus = c => memoire[c] || (memoire[c] = docs(c));
  const fiches = docs(cfg.fiches);
  const normeFiche = f => nonVide(f.raisonSocialeNormalisee) ? f.raisonSocialeNormalisee : texte(f.raisonSociale);
  const parNorme = new Map();
  fiches.forEach(f => { const k = normeFiche(f); if (k) { if (!parNorme.has(k)) parNorme.set(k, []); parNorme.get(k).push(f); } });
  const parId = new Map(fiches.map(f => [idTexte(f._id), f]));
  const suivre = f => { for (let i = 0; i < 10 && f.fusionneeDans && parId.has(f.fusionneeDans); i++) f = parId.get(f.fusionneeDans); return f; };

  const occurrences = [];
  const frequence = new Map();
  for (const s of cfg.sources) {
    for (const d of lus(s.collection)) {
      if (s.champId) {
        const id = lireChemin(d, s.champId);
        if (id) { frequence.set(id, (frequence.get(id) || 0) + 1); continue; } // déjà rattaché
      }
      if (s.filtre && !s.filtre(d)) continue;
      let t = null;
      for (const champ of s.champs) { const v = nonVide(lireChemin(d, champ)); if (v) { t = v; break; } }
      const norme = texte(t);
      if (!norme) continue;
      if (s.champId) n.plus(cle('lus', s.etiquette));
      occurrences.push({ s, d, norme });
    }
  }
  const prochain = existe('compteurs_referentiels')
    ? ((db.compteurs_referentiels.findOne({ _id: cfg.prefixe }) || {}).compteur || 0) : 0;
  let numero = prochain;
  const ficheParNorme = new Map();
  [...new Set(occurrences.map(o => o.norme))].sort().forEach(norme => {
    const ex = parNorme.get(norme) || [];
    if (ex.length > 1) return;                                       // TIERS_AMBIGU
    let f = ex.length === 1 ? suivre(ex[0]) : null;
    if (!f) {
      f = { _id: 'simule-' + norme, code: cfg.prefixe + '-' + String(++numero).padStart(4, '0'),
        raisonSocialeNormalisee: norme, actif: true };
      fiches.push(f); parId.set(f._id, f);
      n.plus('fichesCreees');
    }
    ficheParNorme.set(norme, idTexte(f._id));
  });
  const rattaches = new Set();
  occurrences.forEach(o => {
    const fiche = ficheParNorme.get(o.norme);
    if (!fiche) { n.plus('TIERS_AMBIGU'); return; }
    if (!o.s.champId) return;
    frequence.set(fiche, (frequence.get(fiche) || 0) + 1);
    rattaches.add(o.s.collection + ':' + idTexte(o.d._id));
    n.plus(cle('rattaches', o.s.etiquette));
  });
  const actives = fiches.filter(f => f.actif === true);
  actives.sort((a, b) => ((frequence.get(idTexte(b._id)) || 0) - (frequence.get(idTexte(a._id)) || 0))
    || (String(a.code) < String(b.code) ? -1 : String(a.code) > String(b.code) ? 1 : 0));
  for (let i = 1; i < actives.length; i++) {
    const f = actives[i];
    if (!actives.slice(0, i).some(g => proches(normeFiche(f), normeFiche(g)))) continue;
    if (!casTraite(cfg.nature, cfg.fiches, idTexte(f._id))) n.plus('fichesProches');
  }
  return { n, rattaches };
}

const memoire = {};
const sourceArticles = existe('articles') ? 'articles' : 'stockv2_produits';

// --- Références inchangées par la reprise (contrôles après) --------------------------------------
{
  const prix = new Map(docs(sourceArticles).map(a => [idTexte(a._id), a.prixUnitaire || 0]));
  const quantites = new Map();
  docs('stockv2_etats_stock').forEach(s => {
    const p = idTexte(s.produitId);
    quantites.set(p, (quantites.get(p) || 0) + (s.quantite || 0));
  });
  let valeur = 0;
  quantites.forEach((q, p) => { if (q !== 0 && prix.has(p)) valeur += Math.round(q * prix.get(p)); });
  resultat('avant', 'valeurStock', valeur);
  const bulletins = docs('bulletins_paie');
  resultat('avant', 'bulletinsNombre', bulletins.length);
  resultat('avant', 'bulletinsSommeSalaireBrut', bulletins.reduce((s, b) => s + Number(b.salaireBrut || 0), 0));
  resultat('avant', 'bulletinsSommeNetAPayer', bulletins.reduce((s, b) => s + Number(b.netAPayer || 0), 0));
  resultat('avant', 'bulletinsAvecRib', bulletins.filter(b => nonVide(b.rib)).length);
  // Grilles sans régime IPRES valide : l'écran refuse de les enregistrer ; les RH le complètent
  // avant ou juste après le basculement (aucune migration n'y touche).
  resultat('avant', 'grillesSansRegimeIpres', docs('categories_professionnelles')
    .filter(g => !['REGIME_GENERAL', 'REGIME_COMPLEMENTAIRE'].includes(g.regimeIpres)).length);
}

// --- 0049 : clients --------------------------------------------------------------------------------
{
  const { n, rattaches } = reprise({ fiches: 'clients', prefixe: 'CLI', nature: 'CLIENT_TEXTE', sources: [
    { collection: 'sites_clients', champs: ['raisonSociale'], champId: 'clientId', etiquette: 'sites' },
    { collection: 'stockv2_bons_sortie', filtre: d => d.destinataire && d.destinataire.type === 'CLIENT',
      champs: ['destinataire.clientNom'], champId: 'destinataire.clientId', etiquette: 'bons_sortie' },
    { collection: 'stockv2_chantiers', champs: ['client'], champId: 'clientId', etiquette: 'chantiers' }] }, memoire);
  ['lusSites', 'lusBonsSortie', 'lusChantiers', 'rattachesSites', 'rattachesBonsSortie', 'rattachesChantiers',
    'fichesCreees', 'fichesProches', 'TIERS_AMBIGU'].forEach(k => resultat('0049', k, n.get(k)));
  resultat('0049', 'sitesSansClient', memoire.sites_clients.filter(s => s.actif === true && !lireChemin(s, 'clientId')
    && !rattaches.has('sites_clients:' + idTexte(s._id))).length);
}

// --- 0050 : fournisseurs ---------------------------------------------------------------------------
{
  const n = compteur();
  const articles = memoire[sourceArticles] = docs(sourceArticles);
  const articlesParId = new Map(articles.map(a => [idTexte(a._id), a]));
  const fichesParId = new Map(docs('fournisseurs').map(f => [idTexte(f._id), f]));
  let sansArticle = 0;
  [['production_chimie_matieres_premieres', 'matieres_premieres'], ['produits_phyto', 'phyto']].forEach(([c, etq]) => {
    const extensions = memoire[c] = docs(c);
    extensions.filter(e => 'fournisseur' in e || estTexte(e.fournisseurOrigine)).forEach(e => {
      const t = nonVide(e.fournisseur) || nonVide(e.fournisseurOrigine);
      const article = t && estTexte(e.articleId) ? articlesParId.get(e.articleId) : null;
      if (t && !estTexte(e.articleId)) sansArticle++;
      if (article) {
        const fiche = nonVide(article.fournisseurPrincipalId) ? fichesParId.get(article.fournisseurPrincipalId) : null;
        const duArticle = fiche ? fiche.raisonSociale : nonVide(article.fournisseurPrincipal);
        if (!duArticle) { article.fournisseurPrincipal = t; n.plus(cle('fournisseurRepris', etq)); }
        else if (texte(duArticle) !== texte(t) && !casTraite('FOURNISSEUR_TEXTE', 'articles', e.articleId)) {
          n.plus(cle('fournisseurDivergent', etq)); n.plus('divergents');
        }
      }
      if ('fournisseur' in e) {
        const f = nonVide(e.fournisseur), o = nonVide(e.fournisseurOrigine);
        if (f && !o) { n.plus(cle('fournisseurRenomme', etq)); e.fournisseurOrigine = f; }
        else if (f) n.plus(cle('origineDejaPresente', etq));
        delete e.fournisseur;
      }
    });
  });
  const r = reprise({ fiches: 'fournisseurs', prefixe: 'FRS', nature: 'FOURNISSEUR_TEXTE', sources: [
    { collection: 'stockv2_bons_entree', champs: ['fournisseur'], champId: 'fournisseurId', etiquette: 'bons_entree' },
    { collection: sourceArticles, champs: ['fournisseurPrincipal'], champId: 'fournisseurPrincipalId', etiquette: 'articles' },
    { collection: 'production_chimie_mouvements_stock', champs: ['fournisseur'], champId: 'fournisseurId',
      etiquette: 'receptions_chimie' },
    { collection: 'production_chimie_matieres_premieres', champs: ['fournisseurOrigine'], etiquette: 'matieres_premieres' },
    { collection: 'produits_phyto', champs: ['fournisseurOrigine'], etiquette: 'phyto' }] }, memoire).n;
  ['fournisseurReprisMatieresPremieres', 'fournisseurReprisPhyto', 'fournisseurDivergentMatieresPremieres',
    'fournisseurDivergentPhyto', 'fournisseurRenommeMatieresPremieres', 'fournisseurRenommePhyto',
    'origineDejaPresenteMatieresPremieres', 'origineDejaPresentePhyto', 'divergents'].forEach(k => resultat('0050', k, n.get(k)));
  ['lusBonsEntree', 'lusArticles', 'lusReceptionsChimie', 'rattachesBonsEntree', 'rattachesArticles',
    'rattachesReceptionsChimie', 'fichesCreees', 'fichesProches', 'TIERS_AMBIGU'].forEach(k => resultat('0050', k, r.get(k)));
  resultat('0050', 'extensionsSansArticle', sansArticle);
}

// --- 0051 : grille des salaires datée ----------------------------------------------------------------
const champsPaie = ['numeroIpres', 'numeroCss', 'rib', 'banque'];
const grilles = docs('categories_professionnelles');
{
  const n = compteur();
  grilles.forEach(g => {
    if ('versions' in g) return;
    const paie = {};
    champsPaie.forEach(ch => { const v = nonVide(g[ch]); if (v) { paie[ch] = v; n.plus(cle('paieOrigine', ch)); } });
    if (Object.keys(paie).length) g.paieOrigine = paie;
    n.plus('grillesVersionnees');
  });
  ['grillesVersionnees', 'paieOrigineNumeroipres', 'paieOrigineNumerocss', 'paieOrigineRib', 'paieOrigineBanque']
    .forEach(k => resultat('0051', k, n.get(k)));
}

// --- 0052 : champs de paie des grilles, à trancher (aucune application sans décision) ---------------
// Les lignes « *EmployeActif* » et « *ValeursDistinctes » aident à préparer le fichier de décisions :
// un RIB ou une banque ne va à l'employé que si un seul employé actif est rattaché à la grille ; un
// numéro IPRES ou CSS ne va à l'employeur que si toutes les grilles portent la même valeur.
{
  const n = compteur();
  const actifs = new Set(['ACTIF', 'EN_PERIODE_ESSAI', 'SUSPENDU']);
  const parCode = new Map();
  docs('dossiers_employes').filter(e => actifs.has(e.statut) && estTexte(e.categorieCode))
    .forEach(e => parCode.set(e.categorieCode, (parCode.get(e.categorieCode) || 0) + 1));
  const valeurs = { numeroIpres: new Set(), numeroCss: new Set() };
  grilles.filter(g => g.paieOrigine && typeof g.paieOrigine === 'object').forEach(g => {
    const employes = estTexte(g.code) ? (parCode.get(g.code) || 0) : 0;
    champsPaie.forEach(ch => {
      const v = nonVide(g.paieOrigine[ch]);
      if (!v) return;
      n.plus('champsATrancher');
      if (ch in valeurs) { valeurs[ch].add(v); return; }
      n.plus(ch + (employes === 1 ? 'UnEmployeActif' : employes === 0 ? 'AucunEmployeActif' : 'PlusieursEmployesActifs'));
    });
  });
  resultat('0052', 'champsATrancher', n.get('champsATrancher'));
  ['rib', 'banque'].forEach(ch => ['UnEmployeActif', 'PlusieursEmployesActifs', 'AucunEmployeActif']
    .forEach(s => resultat('0052', ch + s, n.get(ch + s))));
  resultat('0052', 'numeroIpresValeursDistinctes', valeurs.numeroIpres.size);
  resultat('0052', 'numeroCssValeursDistinctes', valeurs.numeroCss.size);
}

// --- 0053 : mode de paiement des employés --------------------------------------------------------------
{
  const n = compteur();
  docs('dossiers_employes', { $or: [{ rib: { $exists: true } }, { banque: { $exists: true } }] }).forEach(e => {
    const rib = nonVide(e.rib), banque = nonVide(e.banque);
    if (e.modePaiement && typeof e.modePaiement === 'object') { if (rib || banque) n.plus('modePaiementDejaPresent'); }
    else if (rib) n.plus('modePaiementVirement');
    else if (banque) n.plus('banqueSansRib');
    n.plus('fichesTraitees');
  });
  ['fichesTraitees', 'modePaiementVirement', 'modePaiementDejaPresent', 'banqueSansRib'].forEach(k => resultat('0053', k, n.get(k)));
}
print('Fin du rapport à blanc 1f (lecture seule, aucune raison sociale, aucun RIB ni numéro affiché).');

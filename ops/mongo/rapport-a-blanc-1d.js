// Rapport à blanc des migrations du lot 1 / 1d — LECTURE SEULE (annexe 1d de basculement-v3.md).
//
// À jouer par le prestataire sur la base de production AVANT le basculement de la V3 (et, si
// possible, une seconde fois la veille), puis à renvoyer à l'équipe de développement :
//
//   mongosh "<URI>" --quiet --file ops/mongo/rapport-a-blanc-1d.js > ~/sauvegardes/rapport-a-blanc-1d.txt
//
// Simule, sans rien écrire, les règles des migrations 0030 (sites des affectations), 0031 (fiches :
// téléphones, doublons), 0032 (fiches legacy), 0025 + 0034 (rattachement des comptes à une fiche),
// dans l'ordre où elles passeront. Affiche seulement des comptages et des motifs : aucun nom,
// téléphone, e-mail ni identifiant. Les décisions des fichiers migrations/decisions/*.csv ne sont pas
// prises en compte : le rapport montre ce qui restera à trancher sans elles.
//
// Lignes au format « [migration] clé : nombre », reprises telles quelles par RapportABlanc1dScriptIT.

const collections = new Set(db.getCollectionNames());
const existe = c => collections.has(c);
const docs = (c, projection) => existe(c) ? db.getCollection(c).find({}, projection).toArray() : [];
const resultat = (migration, cle, n) => print(`[${migration}] ${cle} : ${n}`);

// --- Normalisation (identique à migrations/rapprochement/Normalisation.java) ---------------------
function texte(v) {
  if (v === null || v === undefined) return '';
  return String(v).normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase()
    .replace(/œ/g, 'oe').replace(/æ/g, 'ae').replace(/[^a-z0-9]+/g, ' ').trim();
}
function email(v) {
  const e = v === null || v === undefined ? '' : String(v).replace(/\s+/g, '').toLowerCase();
  return e.includes('@') ? e : '';
}
// {valeur, etat} : etat = VIDE | NORMALISE | NON_NORMALISABLE
function telephone(v) {
  if (v === null || v === undefined || String(v).trim() === '') return { valeur: null, etat: 'VIDE' };
  let chiffres = String(v).replace(/\D/g, '');
  if (chiffres.startsWith('00221')) chiffres = chiffres.slice(5);
  else if (chiffres.startsWith('221') && chiffres.length === 12) chiffres = chiffres.slice(3);
  if (chiffres.length === 9 && /^[73]/.test(chiffres)) return { valeur: '+221' + chiffres, etat: 'NORMALISE' };
  return { valeur: null, etat: 'NON_NORMALISABLE' };
}
const nomComplet = (nom, prenom) => (texte(nom) + ' ' + texte(prenom)).trim();
function levenshtein(a, b) {
  let prec = Array.from({ length: b.length + 1 }, (_, j) => j);
  for (let i = 1; i <= a.length; i++) {
    const cour = [i];
    for (let j = 1; j <= b.length; j++) {
      cour[j] = Math.min(prec[j] + 1, cour[j - 1] + 1, prec[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
    }
    prec = cour;
  }
  return prec[b.length];
}
function nomsConcordent(nomA, prenomA, nomB, prenomB) {
  const a = nomComplet(nomA, prenomA), b = nomComplet(nomB, prenomB);
  if (!a || !b) return false;
  return levenshtein(a, b) <= 2 || levenshtein(a, nomComplet(prenomB, nomB)) <= 2;
}
const strip = v => (v === null || v === undefined ? '' : String(v).trim());
const vide = v => v === null || v === undefined || (typeof v === 'string' && v.trim() === '');
const jour = v => (v instanceof Date ? v.toISOString().slice(0, 10) : v ? String(v) : '');
const ajouter = (m, k, v) => { if (!m.has(k)) m.set(k, []); m.get(k).push(v); };

// --- 0030 : sites des affectations RH ---------------------------------------------------------
const sites = docs('sites_clients', { code: 1, nom: 1 });
const fiches = docs('dossiers_employes');
const aujourdhui = new Date(); aujourdhui.setUTCHours(0, 0, 0, 0);
{
  const libelles = new Map(); // clé normalisée -> {etat, affectations, enCours}
  let rattachees = 0, dejaRattachees = 0, sansLibelle = 0;
  const idsSites = new Set(sites.map(s => String(s._id)));
  let enCours = 0;
  fiches.forEach(f => (f.affectations || []).forEach(a => {
    if (!a) return;
    if (!a.dateSortie || new Date(a.dateSortie) >= aujourdhui) enCours++;
    if (!vide(a.siteId)) { dejaRattachees += idsSites.has(String(a.siteId)) ? 1 : 0; return; }
    const cle = texte(a.site);
    if (!cle) { sansLibelle++; return; }
    let l = libelles.get(cle);
    if (!l) {
      const parCode = sites.filter(s => texte(s.code) === cle);
      const trouves = parCode.length ? parCode : sites.filter(s => texte(s.nom) === cle);
      l = { etat: trouves.length === 1 ? 'RATTACHE' : trouves.length > 1 ? 'SITE_AMBIGU' : 'SITE_INCONNU', affectations: 0, enCours: 0 };
      libelles.set(cle, l);
    }
    if (l.etat === 'RATTACHE') { rattachees++; return; }
    l.affectations++;
    if (!a.dateSortie || new Date(a.dateSortie) >= aujourdhui) l.enCours++;
  }));
  resultat('0030', 'sites', sites.length);
  resultat('0030', 'affectationsEnCours', enCours);
  resultat('0030', 'rattachees', rattachees);
  resultat('0030', 'dejaRattachees', dejaRattachees);
  resultat('0030', 'sansLibelle', sansLibelle);
  let ambigus = 0, inconnus = 0, historiques = 0, nonRattachees = 0, enCoursNonRattachees = 0;
  libelles.forEach(l => {
    if (l.etat === 'RATTACHE') return;
    if (l.etat === 'SITE_AMBIGU') ambigus++; else inconnus++;
    if (l.enCours === 0) historiques++;
    nonRattachees += l.affectations; enCoursNonRattachees += l.enCours;
  });
  resultat('0030', 'SITE_AMBIGU', ambigus);
  resultat('0030', 'SITE_INCONNU', inconnus);
  resultat('0030', 'libellesHistoriquesSeulement', historiques);
  resultat('0030', 'affectationsNonRattachees', nonRattachees);
  resultat('0030', 'affectationsEnCoursNonRattachees', enCoursNonRattachees);
}

// --- 0031 : fiches du Personnel (téléphones, doublons, sans fusion) ---------------------------
// Les fiches simulées gardent le téléphone que la 0031 leur laisserait (utilisé par 0032 et 0034).
{
  let nonNormalisables = 0, normalises = 0, retires = 0;
  const parTel = new Map();
  fiches.forEach(f => {
    const t = telephone(f.telephone);
    f._tel = null;
    if (t.etat === 'NON_NORMALISABLE') { nonNormalisables++; return; }
    if (t.etat === 'NORMALISE') ajouter(parTel, t.valeur, f);
  });
  let groupesTel = 0;
  parTel.forEach((groupe, valeur) => {
    if (groupe.length === 1) { groupe[0]._tel = valeur; normalises++; return; }
    groupesTel++; retires += groupe.length;
  });
  resultat('0031', 'fiches', fiches.length);
  resultat('0031', 'telephonesNormalises', normalises);
  resultat('0031', 'TELEPHONE_NON_NORMALISABLE', nonNormalisables);
  resultat('0031', 'TELEPHONE_EN_DOUBLE', groupesTel);
  resultat('0031', 'telephonesRetiresDoublon', retires);
  const groupes = cle => {
    const m = new Map();
    fiches.forEach(f => { const k = cle(f); if (k) ajouter(m, k, f); });
    return [...m.values()].filter(g => g.length > 1).length;
  };
  resultat('0031', 'DOUBLON_MATRICULE', groupes(f => strip(f.matricule)));
  resultat('0031', 'DOUBLON_AGENT_ID', groupes(f => strip(f.agentId)));
  resultat('0031', 'DOUBLON_NOM_NAISSANCE', groupes(f => {
    const n = nomComplet(f.nom, f.prenom);
    return n && f.dateNaissance ? n + '|' + jour(f.dateNaissance) : '';
  }));
}

// --- 0032 : fiches legacy (employes_complet, puis employes) -----------------------------------
{
  const parAgent = new Map(), parMatricule = new Map(), parTel = new Map(), parEmail = new Map();
  const historiques = new Set();
  fiches.forEach(f => {
    if (!vide(f.agentId)) parAgent.set(strip(f.agentId), f);
    if (!vide(f.matricule)) parMatricule.set(strip(f.matricule), f);
    if (f._tel) ajouter(parTel, f._tel, f);
    const e = email(f.email); if (e) ajouter(parEmail, e, f);
    (f.idsHistoriques || []).forEach(h => historiques.add(h));
  });
  const compte = { lies: 0, dejaRapproches: 0, AGENTID_NOM_DIVERGENT: 0, MATRICULE_NOM_DIVERGENT: 0, CONFLIT_CHAMP: 0, RAPPROCHEMENT_FAIBLE: 0, ORPHELIN: 0 };
  const lus = {};
  for (const [collection, archive] of [['employes_complet', 'archive_employes_complet'], ['employes', 'archive_employes']]) {
    const source = existe(collection) && db.getCollection(collection).countDocuments({}) > 0 ? collection : archive;
    const complet = collection === 'employes_complet';
    const liste = docs(source);
    lus[collection] = liste.length;
    liste.forEach(d => {
      if (historiques.has(collection + ':' + String(d._id))) { compte.dejaRapproches++; return; }
      let agentId = strip(d.agentId);
      if (!agentId && !complet) agentId = strip(d.codeSecret);
      const matricule = complet ? strip(d.matricule) : '';
      const tels = [];
      (complet ? ['telephone1', 'telephone2'] : ['numero']).forEach(c => {
        const t = telephone(d[c]).valeur; if (t && !tels.includes(t)) tels.push(t);
      });
      const mail = complet ? email(d.email) : '';
      let candidat = null, motifNom = null;
      if (agentId && parAgent.has(agentId)) { candidat = parAgent.get(agentId); motifNom = 'AGENTID_NOM_DIVERGENT'; }
      else if (matricule && parMatricule.has(matricule)) { candidat = parMatricule.get(matricule); motifNom = 'MATRICULE_NOM_DIVERGENT'; }
      if (candidat) {
        if (!nomsConcordent(d.nom, d.prenom, candidat.nom, candidat.prenom)) { compte[motifNom]++; return; }
        const naissance = complet ? d.dateNaissance : null;
        const conflit = (naissance && candidat.dateNaissance && jour(naissance) !== jour(candidat.dateNaissance))
          || (mail && email(candidat.email) && mail !== email(candidat.email))
          || (candidat._tel && tels.length && !tels.includes(candidat._tel));
        if (conflit) { compte.CONFLIT_CHAMP++; return; }
        compte.lies++; return;
      }
      const faibles = new Set();
      tels.forEach(t => { const f = parTel.get(t) || []; if (f.length === 1) faibles.add(String(f[0]._id)); });
      if (mail) { const f = parEmail.get(mail) || []; if (f.length === 1) faibles.add(String(f[0]._id)); }
      compte[faibles.size ? 'RAPPROCHEMENT_FAIBLE' : 'ORPHELIN']++;
    });
  }
  resultat('0032', 'lusEmployesComplet', lus.employes_complet);
  resultat('0032', 'lusEmployes', lus.employes);
  Object.keys(compte).forEach(k => resultat('0032', k, compte[k]));
}

// --- 0025 puis 0034 : comptes à rattacher à une fiche -----------------------------------------
// Avant 1g (production) : comptes = login + utilisateur, fusionnés par e-mail (0025, qui rattache
// déjà quand une seule fiche porte l'e-mail). Après 1g : comptes INTERNE à relier.
{
  const parMatricule = new Map(), parEmail = new Map(), parTel = new Map();
  fiches.forEach(f => {
    if (!vide(f.matricule)) ajouter(parMatricule, strip(f.matricule), String(f._id));
    const e = email(f.email); if (e) ajouter(parEmail, e, String(f._id));
    if (f._tel) ajouter(parTel, f._tel, String(f._id));
  });
  const fichesLiees = new Set();
  let comptes = [];
  if (existe('comptes') && db.comptes.countDocuments({}) > 0) {
    db.comptes.find({}).forEach(c => {
      if (c.employeId) { fichesLiees.add(String(c.employeId)); return; }
      if (c.aRelier === true && c.type === 'INTERNE') comptes.push({ id: c._id, email: (c.identifiants || {}).email, telephone: (c.identifiants || {}).telephone });
    });
  } else {
    // 0025 : un compte par e-mail ; son id est celui de « utilisateur » s'il existe, sinon de « login ».
    // Elle ne reprend ni téléphone ni matricule dans le compte (le matricule est relu par la 0034).
    const parMail = new Map();
    docs('login').forEach(d => { const e = email(d.email); if (e) parMail.set(e, d); });
    docs('utilisateur').forEach(d => { const e = email(d.email); if (e) parMail.set(e, d); });
    let liesA0025 = 0;
    parMail.forEach((d, e) => {
      const f = parEmail.get(e) || [];
      if (f.length === 1) { liesA0025++; fichesLiees.add(f[0]); return; }
      comptes.push({ id: d._id, email: e, telephone: null });
    });
    resultat('0025', 'comptes', parMail.size);
    resultat('0025', 'rattachesParEmail', liesA0025);
  }
  const anciens = ['archive_utilisateur', 'utilisateur'];
  const matriculeAncien = id => {
    for (const c of anciens) {
      if (!existe(c)) continue;
      const d = db.getCollection(c).findOne({ _id: id });
      if (d && !vide(d.matricule)) return strip(d.matricule);
    }
    return null;
  };
  const r = { comptesARelier: comptes.length, lieParCritereMatricule: 0, lieParCritereEmail: 0, lieParCritereTelephone: 0,
    AUCUNE_FICHE: 0, FICHES_MULTIPLES: 0, CRITERES_CONTRADICTOIRES: 0, FICHE_DEJA_LIEE: 0 };
  comptes.forEach(c => {
    const criteres = [];
    const m = matriculeAncien(c.id); if (m) criteres.push(['Matricule', parMatricule.get(m) || []]);
    const e = email(c.email); if (e) criteres.push(['Email', parEmail.get(e) || []]);
    const t = telephone(c.telephone).valeur; if (t) criteres.push(['Telephone', parTel.get(t) || []]);
    const decisif = criteres.find(([, f]) => f.length > 0);
    if (!decisif) { r.AUCUNE_FICHE++; return; }
    if (decisif[1].length > 1) { r.FICHES_MULTIPLES++; return; }
    const fiche = decisif[1][0];
    if (criteres.some(([, f]) => f.some(x => x !== fiche))) { r.CRITERES_CONTRADICTOIRES++; return; }
    if (fichesLiees.has(fiche)) { r.FICHE_DEJA_LIEE++; return; }
    fichesLiees.add(fiche);
    r['lieParCritere' + decisif[0]]++;
  });
  Object.keys(r).forEach(k => resultat('0034', k, r[k]));
}

print('Fin du rapport à blanc 1d (lecture seule, aucune donnée personnelle affichée).');

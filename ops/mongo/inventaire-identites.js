// Inventaire des identités de personnes — LECTURE SEULE (lot 1 / 1d, D8, conception §3.1).
//
// À jouer par le prestataire sur la base de production, AVANT le basculement de la V3, puis à
// renvoyer à l'équipe de développement (annexe 1d de docs/exploitation/basculement-v3.md) :
//
//   mongosh "<URI>" --quiet --file ops/mongo/inventaire-identites.js > ~/sauvegardes/inventaire-identites.txt
//
// N'écrit rien. N'affiche AUCUNE donnée personnelle : seulement des nombres (documents, groupes
// en double, comptes par critère de rattachement). Aucun nom, téléphone, e-mail ni identifiant.
//
// Normalisation (conception §3.0 règle 6, décision du 09/12) :
//  - texte : minuscules, sans accents, ponctuation remplacée par une espace, espaces réduites ;
//  - e-mail : minuscules, sans espaces ;
//  - téléphone : chiffres seuls ; 00221 / +221 retirés ; 9 chiffres commençant par 7 ou 3 → +221… ;
//    tout autre format est « non normalisable ».

const collections = new Set(db.getCollectionNames());
const existe = c => collections.has(c);
const docs = (c, projection) => existe(c) ? db.getCollection(c).find({}, projection).toArray() : [];

function texte(v) {
  if (v === null || v === undefined) return '';
  return String(v).normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase()
    .replace(/œ/g, 'oe').replace(/æ/g, 'ae').replace(/[^a-z0-9]+/g, ' ').trim();
}
function email(v) {
  const e = v === null || v === undefined ? '' : String(v).replace(/\s+/g, '').toLowerCase();
  return e.includes('@') ? e : '';
}
// Renvoie {valeur, etat} : etat = VIDE | NORMALISE | NON_NORMALISABLE.
function telephone(v) {
  if (v === null || v === undefined || String(v).trim() === '') return { valeur: '', etat: 'VIDE' };
  let chiffres = String(v).replace(/\D/g, '');
  if (chiffres.startsWith('00221')) chiffres = chiffres.slice(5);
  else if (chiffres.startsWith('221') && chiffres.length === 12) chiffres = chiffres.slice(3);
  if (chiffres.length === 9 && /^[73]/.test(chiffres)) return { valeur: '+221' + chiffres, etat: 'NORMALISE' };
  return { valeur: '', etat: 'NON_NORMALISABLE' };
}
function dateJour(v) {
  if (!v) return '';
  const d = v instanceof Date ? v : new Date(v);
  return isNaN(d.getTime()) ? String(v) : d.toISOString().slice(0, 10);
}
// Nombre de groupes (valeur partagée par au moins 2 documents) et de documents concernés.
function doublons(valeurs) {
  const parValeur = new Map();
  valeurs.filter(v => v).forEach(v => parValeur.set(v, (parValeur.get(v) || 0) + 1));
  let groupes = 0, documents = 0;
  parValeur.forEach(n => { if (n > 1) { groupes++; documents += n; } });
  return { groupes, documents };
}
const ligne = (libelle, valeur) => print(`  ${libelle.padEnd(62, '.')} ${valeur}`);
const fmtDoublons = d => `${d.groupes} groupe(s), ${d.documents} document(s)`;

// ---------------------------------------------------------------------------------------------
print('=== 1. Collections qui portent une identité de personne (nombre de documents) ===');
const PORTEURS = [
  'dossiers_employes', 'employes_complet', 'employes', 'pointages', 'comptes', 'login', 'utilisateur',
  'archive_login', 'archive_utilisateur', 'conges', 'rh_absences', 'heures_supplementaires',
  'bulletins_paie', 'declarations_sociales', 'contrats', 'documents_employes', 'participations_formation',
  'sanctions', 'besoins_formation', 'evaluations_periodiques', 'formations', 'terrain_affectations',
  'terrain_pointages', 'terrain_interventions', 'applications_phyto', 'terrain_alertes',
  'terrain_controles', 'terrain_evenements_materiel', 'terrain_maintenances_programmees',
  'stockv2_bons_entree', 'stockv2_bons_sortie', 'production_chimie_ordres_fabrication',
  'production_chimie_controles_qualite', 'sites_clients',
];
PORTEURS.forEach(c => ligne(c, existe(c) ? db.getCollection(c).countDocuments({}) : 'absente'));

// ---------------------------------------------------------------------------------------------
print('\n=== 2. Références vers une fiche du Personnel (employeId) : absentes ou mortes ===');
const dossiers = docs('dossiers_employes',
  { matricule: 1, agentId: 1, nom: 1, prenom: 1, dateNaissance: 1, telephone: 1, email: 1 });
const idsDossiers = new Set(dossiers.map(d => String(d._id)));
const REFERENCES = [
  ['conges', 'employeId'], ['rh_absences', 'employeId'], ['heures_supplementaires', 'employeId'],
  ['bulletins_paie', 'employeId'], ['contrats', 'employeId'], ['documents_employes', 'employeId'],
  ['participations_formation', 'employeId'], ['sanctions', 'employeId'], ['besoins_formation', 'employeId'],
  ['evaluations_periodiques', 'employeId'], ['terrain_affectations', 'employeId'],
  ['terrain_pointages', 'employeId'], ['terrain_interventions', 'employeId'],
  ['applications_phyto', 'employeId'], ['terrain_alertes', 'employeId'],
  ['stockv2_bons_sortie', 'destinataire.agentId'], ['stockv2_bons_entree', 'demandeurId'],
  ['stockv2_bons_sortie', 'demandeurId'], ['production_chimie_ordres_fabrication', 'operateurResponsableId'],
];
for (const [c, champ] of REFERENCES) {
  if (!existe(c)) { ligne(`${c}.${champ}`, 'collection absente'); continue; }
  let sans = 0, mortes = 0;
  db.getCollection(c).find({}, { [champ]: 1 }).forEach(d => {
    const v = champ.split('.').reduce((o, k) => (o === null || o === undefined ? undefined : o[k]), d);
    if (v === null || v === undefined || v === '') sans++;
    else if (!idsDossiers.has(String(v))) mortes++;
  });
  ligne(`${c}.${champ}`, `${sans} sans référence, ${mortes} vers une fiche inexistante`);
}
if (existe('pointages')) {
  const agentIds = new Set(dossiers.map(d => d.agentId).filter(v => v));
  let sans = 0;
  db.pointages.find({}, { codeSecret: 1 }).forEach(p => { if (!agentIds.has(p.codeSecret)) sans++; });
  ligne('pointages.codeSecret (agentId d\'une fiche)', `${sans} sans fiche correspondante`);
}

// ---------------------------------------------------------------------------------------------
print('\n=== 3. Doublons probables (comptages seulement) ===');
const legacy = docs('employes_complet',
  { matricule: 1, agentId: 1, nom: 1, prenom: 1, dateNaissance: 1, telephone1: 1, telephone2: 1, email: 1 });
const miroir = docs('employes', { agentId: 1, codeSecret: 1, nom: 1, prenom: 1, numero: 1 });

function profil(nom, liste, tels) {
  print(`  -- ${nom} (${liste.length} document(s))`);
  ligne('même matricule', fmtDoublons(doublons(liste.map(d => texte(d.matricule)))));
  ligne('même agentId', fmtDoublons(doublons(liste.map(d => texte(d.agentId)))));
  const t = liste.map(tels);
  ligne('même téléphone normalisé', fmtDoublons(doublons(t.map(x => x.valeur))));
  ligne('téléphones non normalisables', t.filter(x => x.etat === 'NON_NORMALISABLE').length);
  ligne('même nom + prénom + date de naissance', fmtDoublons(doublons(liste.map(d =>
    d.dateNaissance ? `${texte(d.nom)}|${texte(d.prenom)}|${dateJour(d.dateNaissance)}` : ''))));
  ligne('même e-mail', fmtDoublons(doublons(liste.map(d => email(d.email)))));
}
profil('dossiers_employes', dossiers, d => telephone(d.telephone));
profil('employes_complet', legacy, d => telephone(d.telephone1));
profil('employes', miroir, d => telephone(d.numero));

// Croisé : combien de fiches legacy trouveraient une fiche du Personnel, par critère (§3.1).
function croise(nom, liste, tel) {
  const index = cle => {
    const m = new Map();
    dossiers.forEach(d => { const v = cle(d); if (v) m.set(v, (m.get(v) || 0) + 1); });
    return m;
  };
  const parAgent = index(d => texte(d.agentId)), parMatricule = index(d => texte(d.matricule));
  const parTel = index(d => telephone(d.telephone).valeur), parEmail = index(d => email(d.email));
  const compte = { agentId: 0, matricule: 0, faible: 0, ambigu: 0, orphelin: 0 };
  liste.forEach(s => {
    const a = parAgent.get(texte(s.agentId)) || 0, m = parMatricule.get(texte(s.matricule)) || 0;
    const t = parTel.get(tel(s).valeur) || 0, e = parEmail.get(email(s.email)) || 0;
    if (a === 1) compte.agentId++;
    else if (m === 1) compte.matricule++;
    else if (a > 1 || m > 1) compte.ambigu++;
    else if (t === 1 || e === 1) compte.faible++;
    else compte.orphelin++;
  });
  print(`  -- ${nom} → dossiers_employes`);
  ligne('candidat unique par agentId (nom à contrôler)', compte.agentId);
  ligne('candidat unique par matricule (nom à contrôler)', compte.matricule);
  ligne('ambigu (plusieurs fiches sur la même clé)', compte.ambigu);
  ligne('rapprochement faible (téléphone ou e-mail seulement)', compte.faible);
  ligne('orphelin (aucune fiche)', compte.orphelin);
}
croise('employes_complet', legacy, d => telephone(d.telephone1));
croise('employes', miroir, d => telephone(d.numero));

// ---------------------------------------------------------------------------------------------
print('\n=== 4. Comptes sans fiche du Personnel : rattachement possible par critère ===');
// Après 1g : comptes.aRelier ; avant 1g (production) : login + utilisateur.
let sources;
if (existe('comptes')) {
  sources = docs('comptes', { aRelier: 1, employeId: 1, type: 1, identifiants: 1, matricule: 1 })
    .filter(c => c.aRelier === true || (!c.employeId && c.type === 'INTERNE'))
    .map(c => ({ matricule: c.matricule, email: (c.identifiants || {}).email, telephone: (c.identifiants || {}).telephone }));
  print(`  (source : comptes à relier, ${sources.length})`);
} else {
  sources = docs('utilisateur', { email: 1, matricule: 1, telephone: 1 })
    .concat(docs('login', { email: 1, matricule: 1, telephone: 1 }));
  print(`  (source : utilisateur + login avant 1g, ${sources.length} ; un même e-mail peut y figurer deux fois)`);
}
const fichesPar = cle => {
  const m = new Map();
  dossiers.forEach(d => { const v = cle(d); if (v) m.set(v, (m.get(v) || 0) + 1); });
  return m;
};
const fMat = fichesPar(d => texte(d.matricule)), fMail = fichesPar(d => email(d.email));
const fTel = fichesPar(d => telephone(d.telephone).valeur);
const r = { matricule: 0, email: 0, telephone: 0, multiples: 0, aucune: 0 };
sources.forEach(s => {
  const m = fMat.get(texte(s.matricule)) || 0, e = fMail.get(email(s.email)) || 0;
  const t = fTel.get(telephone(s.telephone).valeur) || 0;
  if (m === 1) r.matricule++;
  else if (e === 1) r.email++;
  else if (t === 1) r.telephone++;
  else if (m > 1 || e > 1 || t > 1) r.multiples++;
  else r.aucune++;
});
ligne('rattachable par matricule', r.matricule);
ligne('rattachable par e-mail', r.email);
ligne('rattachable par téléphone', r.telephone);
ligne('plusieurs fiches candidates (écran de rapprochement)', r.multiples);
ligne('aucune fiche (écran : LIER, EXTERNE ou TECHNIQUE)', r.aucune);

// ---------------------------------------------------------------------------------------------
print('\n=== 5. Sites des affectations RH (libellés, §3.2) ===');
const sites = docs('sites_clients', { code: 1, nom: 1 });
const parCode = new Map(), parNom = new Map();
sites.forEach(s => {
  [[parCode, texte(s.code)], [parNom, texte(s.nom)]].forEach(([m, v]) => { if (v) m.set(v, (m.get(v) || 0) + 1); });
});
const libelles = new Map();
docs('dossiers_employes', { affectations: 1 }).forEach(d =>
  (d.affectations || []).forEach(a => { const l = texte(a.site); if (l) libelles.set(l, (libelles.get(l) || 0) + 1); }));
const s = { unique: 0, ambigu: 0, inconnu: 0, affectationsSansSite: 0 };
libelles.forEach((n, l) => {
  const c = parCode.get(l) || 0, no = parNom.get(l) || 0;
  if (c === 1 || (c === 0 && no === 1)) s.unique++;
  else if (c > 1 || no > 1) s.ambigu++;
  else { s.inconnu++; s.affectationsSansSite += n; }
});
ligne('sites_clients', sites.length);
ligne('libellés distincts dans les affectations', libelles.size);
ligne('libellés rattachables à un seul site', s.unique);
ligne('libellés ambigus (SITE_AMBIGU)', s.ambigu);
ligne('libellés sans site (SITE_INCONNU)', s.inconnu);
ligne('affectations concernées par SITE_INCONNU', s.affectationsSansSite);
ligne('sites sans GPS', sites.length === 0 ? 0 : db.sites_clients.countDocuments({ 'coordonnees.latitude': { $exists: false } }));

print('\nFin de l\'inventaire (lecture seule, aucune donnée personnelle affichée).');

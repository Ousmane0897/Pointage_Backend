// Contrôles après les migrations du lot 1 / 1d — LECTURE SEULE (annexe 1d de basculement-v3.md).
//
// À jouer par le prestataire après le démarrage de la V3 (étape 10), puis à renvoyer :
//
//   mongosh "<URI>" --quiet --file ops/mongo/controles-apres-1d.js > ~/sauvegardes/controles-apres-1d.txt
//
// Comptages seulement, aucune donnée personnelle. Lignes au format « clé : nombre ».
// Un libellé de site présent seulement dans des affectations closes n'ouvre pas de cas à trancher.
// Attendus : les lignes marquées (attendu 0) valent 0 ; « affectationsEnCours » est égal à la ligne
// « [0030] affectationsEnCours » du rapport à blanc joué avant le basculement (effectif inchangé).

const existe = c => db.getCollectionNames().includes(c);
const ligne = (cle, n) => print(`${cle} : ${n}`);
const aujourdhui = new Date(); aujourdhui.setUTCHours(0, 0, 0, 0);

const fiches = db.dossiers_employes.find({}, { affectations: 1 }).toArray();
const idsFiches = new Set(fiches.map(f => String(f._id)));
const idsSites = new Set(db.sites_clients.find({}, { _id: 1 }).toArray().map(s => String(s._id)));
const enAttente = (nature, collection) => new Set(db.rapprochements
  .find({ nature, statut: 'A_TRAITER' }, { objetId: 1, collectionObjet: 1 }).toArray()
  .filter(r => !collection || r.collectionObjet === collection).map(r => String(r.objetId)));

// 1. Comptes INTERNE sans fiche valide, hors cas en attente à l'écran de rapprochement
const comptesEnAttente = enAttente('COMPTE');
let sansFiche = 0, ficheMorte = 0;
db.comptes.find({ type: 'INTERNE' }, { employeId: 1 }).forEach(c => {
  if (comptesEnAttente.has(String(c._id))) return;
  if (!c.employeId) sansFiche++;
  else if (!idsFiches.has(String(c.employeId))) ficheMorte++;
});
ligne('comptesInterneSansFicheHorsAttente (attendu 0)', sansFiche);
ligne('comptesVersFicheInexistante (attendu 0)', ficheMorte);
ligne('rapprochementsComptesEnAttente', comptesEnAttente.size);

// 2. Affectations en cours : rattachées à un site, ou libellé en attente (SITE_LIBELLE)
const libellesEnAttente = db.rapprochements.countDocuments({ nature: 'SITE_LIBELLE', statut: 'A_TRAITER' });
let enCours = 0, avecSite = 0, sansSite = 0, siteMort = 0;
fiches.forEach(f => (f.affectations || []).forEach(a => {
  if (!a || (a.dateSortie && new Date(a.dateSortie) < aujourdhui)) return;
  enCours++;
  if (!a.siteId) sansSite++;
  else if (idsSites.has(String(a.siteId))) avecSite++;
  else siteMort++;
}));
ligne('affectationsEnCours', enCours);
ligne('affectationsEnCoursAvecSite', avecSite);
ligne('affectationsEnCoursSansSite', sansSite);
ligne('affectationsVersSiteInexistant (attendu 0)', siteMort);
ligne('rapprochementsLibellesEnAttente', libellesEnAttente);

// 3. Références mortes vers une fiche du Personnel (employeId renseigné mais inconnu)
let mortes = 0;
['conges', 'rh_absences', 'heures_supplementaires', 'bulletins_paie', 'contrats', 'documents_employes',
  'terrain_affectations', 'terrain_pointages', 'terrain_interventions', 'terrain_alertes'].forEach(c => {
  if (!existe(c)) return;
  db.getCollection(c).find({ employeId: { $nin: [null, ''] } }, { employeId: 1 }).forEach(d => {
    if (!idsFiches.has(String(d.employeId))) mortes++;
  });
});
ligne('referencesVersFicheInexistante', mortes);

// 4. Legacy archivé, cas des fiches en attente
ligne('employesCompletRestant (attendu 0)', existe('employes_complet') ? db.employes_complet.countDocuments() : 0);
ligne('employesRestant (attendu 0)', existe('employes') ? db.employes.countDocuments() : 0);
ligne('archiveEmployesComplet', existe('archive_employes_complet') ? db.archive_employes_complet.countDocuments() : 0);
ligne('archiveEmployes', existe('archive_employes') ? db.archive_employes.countDocuments() : 0);
['DOUBLON_FICHE', 'FICHE_LEGACY'].forEach(n =>
  ligne('rapprochements' + (n === 'DOUBLON_FICHE' ? 'Doublons' : 'Legacy') + 'EnAttente',
    db.rapprochements.countDocuments({ nature: n, statut: 'A_TRAITER' })));
print('Fin des contrôles 1d (lecture seule, aucune donnée personnelle affichée).');

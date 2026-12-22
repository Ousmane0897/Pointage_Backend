// Contrôles après les migrations du lot 1 / 1f — LECTURE SEULE (annexe 1f de basculement-v3.md).
//
// À jouer par le prestataire après le démarrage de la V3, après les contrôles 1e, puis à renvoyer :
//
//   mongosh "<URI>" --quiet --file ops/mongo/controles-apres-1f.js > ~/sauvegardes/controles-apres-1f.txt
//
// Comptages seulement, aucune raison sociale, aucun RIB ni numéro. Lignes au format « clé : nombre ».
// Attendus : les lignes marquées (attendu 0) valent 0 ; les autres sont égales aux lignes du rapport
// à blanc 1f indiquées entre crochets (cas laissés en attente, à trancher à l'écran « Cas à trancher »
// du Commercial, des Finances ou de la grille des salaires, ou références qui ne doivent pas bouger),
// moins les décisions des fichiers appliquées au démarrage.

const existe = c => db.getCollectionNames().includes(c);
const ligne = (cle, n) => print(`${cle} : ${n}`);
const idTexte = v => (v && v._bsontype === 'ObjectId') ? v.toHexString() : String(v);
const estTexte = v => typeof v === 'string';
const nonVide = v => estTexte(v) && v.trim() ? v.trim() : null;
const docs = (c, filtre, projection) => existe(c) ? db.getCollection(c).find(filtre || {}, projection || {}).toArray() : [];
const compter = (c, filtre) => existe(c) ? db.getCollection(c).countDocuments(filtre) : 0;
const ouverts = (nature, motif) => compter('rapprochements', { nature, motif, statut: 'A_TRAITER' });
const lireChemin = (d, chemin) => chemin.split('.').reduce((v, p) => (v && typeof v === 'object') ? v[p] : undefined, d);
const ids = c => new Set(docs(c, {}, { _id: 1 }).map(d => idTexte(d._id)));

// 1. Aucune référence vers une fiche inexistante
const orphelins = (fiches, refs) => refs.reduce((n, [c, champ]) => n + docs(c, { [champ]: { $type: 'string', $ne: '' } },
  { [champ]: 1 }).filter(d => !fiches.has(lireChemin(d, champ))).length, 0);
const clients = ids('clients'), fournisseurs = ids('fournisseurs');
ligne('referencesClientInexistantes (attendu 0)', orphelins(clients, [['sites_clients', 'clientId'],
  ['stockv2_bons_sortie', 'destinataire.clientId'], ['stockv2_chantiers', 'clientId'], ['contrats_clients', 'clientId']]));
ligne('referencesFournisseurInexistantes (attendu 0)', orphelins(fournisseurs, [['stockv2_bons_entree', 'fournisseurId'],
  ['articles', 'fournisseurPrincipalId'], ['production_chimie_mouvements_stock', 'fournisseurId']]));

// 2. Un site rattaché à un contrat figure dans la liste des sites de ce contrat
{
  const contrats = new Map(docs('contrats_clients', {}, { sites: 1 })
    .map(c => [idTexte(c._id), new Set((c.sites || []).map(s => s.siteId))]));
  ligne('sitesHorsDeLeurContrat (attendu 0)', docs('sites_clients', { contratClientId: { $type: 'string', $ne: '' } },
    { contratClientId: 1 }).filter(s => !(contrats.get(s.contratClientId) || new Set()).has(idTexte(s._id))).length);
}

// 3. Plus de fournisseur propre aux extensions de l'article (0050)
ligne('extensionsAvecChampFournisseur (attendu 0)', compter('production_chimie_matieres_premieres', { fournisseur: { $exists: true } })
  + compter('produits_phyto', { fournisseur: { $exists: true } }));

// 4. Grille datée et champs de paie (0051, 0052)
ligne('grillesSansVersions (attendu 0)', compter('categories_professionnelles', { versions: { $exists: false } }));
ligne('grillesAvecChampsPaieALaRacine (attendu 0)', compter('categories_professionnelles', { $or: ['numeroIpres', 'numeroCss',
  'rib', 'banque'].map(ch => ({ [ch]: { $exists: true } })) }));

// 5. Employés (0053)
ligne('employesAvecRibOuBanque (attendu 0)', compter('dossiers_employes', { $or: [{ rib: { $exists: true } }, { banque: { $exists: true } }] }));

// 6. Fiches reprises et cas laissés en attente
ligne('fichesClientsReprises [0049 fichesCreees]', compter('clients', { creePar: 'migration 0049-clients-reprise' }));
ligne('sitesRattaches [0049 rattachesSites]', compter('sites_clients', { raisonSocialeOrigine: { $exists: true } }));
ligne('sitesActifsSansClient [0049 sitesSansClient]', compter('sites_clients', { actif: true,
  $or: [{ clientId: { $not: { $type: 'string' } } }, { clientId: '' }] }));
ligne('documentsClientEnAttente [0049 TIERS_AMBIGU]', ouverts('CLIENT_TEXTE', 'TIERS_AMBIGU'));
ligne('casClientsProches [0049 fichesProches]', ouverts('CLIENT_TEXTE', 'TIERS_PROCHE'));
ligne('fichesFournisseursReprises [0050 fichesCreees]', compter('fournisseurs', { creePar: 'migration 0050-fournisseurs-reprise' }));
ligne('documentsFournisseurEnAttente [0050 TIERS_AMBIGU]', ouverts('FOURNISSEUR_TEXTE', 'TIERS_AMBIGU'));
ligne('casFournisseursProches [0050 fichesProches]', ouverts('FOURNISSEUR_TEXTE', 'TIERS_PROCHE'));
ligne('casFournisseurDivergent [0050 divergents]', ouverts('FOURNISSEUR_TEXTE', 'FOURNISSEUR_DIVERGENT'));
ligne('champsPaieATrancher [0052 champsATrancher]', ouverts('GRILLE_CHAMP_PAIE', 'CHAMP_PAIE_A_TRANCHER'));
ligne('employesModePaiementVirement [0053 modePaiementVirement]', compter('dossiers_employes', { 'modePaiement.type': 'VIREMENT' }));

// 7. Valeur du stock et bulletins inchangés
{
  const prix = new Map(docs('articles', {}, { prixUnitaire: 1 }).map(a => [idTexte(a._id), a.prixUnitaire || 0]));
  const quantites = new Map();
  docs('stockv2_etats_stock', {}, { produitId: 1, quantite: 1 }).forEach(s => {
    const p = idTexte(s.produitId);
    quantites.set(p, (quantites.get(p) || 0) + (s.quantite || 0));
  });
  let valeur = 0;
  quantites.forEach((q, p) => { if (q !== 0 && prix.has(p)) valeur += Math.round(q * prix.get(p)); });
  ligne('valeurStock [avant valeurStock]', valeur);
  const bulletins = docs('bulletins_paie', {}, { salaireBrut: 1, netAPayer: 1, rib: 1 });
  ligne('bulletinsNombre [avant bulletinsNombre]', bulletins.length);
  ligne('bulletinsSommeSalaireBrut [avant bulletinsSommeSalaireBrut]', bulletins.reduce((s, b) => s + Number(b.salaireBrut || 0), 0));
  ligne('bulletinsSommeNetAPayer [avant bulletinsSommeNetAPayer]', bulletins.reduce((s, b) => s + Number(b.netAPayer || 0), 0));
  ligne('bulletinsAvecRib [avant bulletinsAvecRib]', bulletins.filter(b => nonVide(b.rib)).length);
}

// 8. Grilles sans régime IPRES valide (l'écran refuse de les enregistrer) : à compléter par les RH
ligne('grillesSansRegimeIpres [avant grillesSansRegimeIpres]', docs('categories_professionnelles', {}, { regimeIpres: 1 })
  .filter(g => !['REGIME_GENERAL', 'REGIME_COMPLEMENTAIRE'].includes(g.regimeIpres)).length);
print('Fin des contrôles 1f (lecture seule, aucune raison sociale, aucun RIB ni numéro affiché).');

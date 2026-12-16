// Contrôles après les migrations du lot 1 / 1e — LECTURE SEULE (annexe 1e de basculement-v3.md).
//
// À jouer par le prestataire après le démarrage de la V3, après les contrôles 1d-2, puis à renvoyer :
//
//   mongosh "<URI>" --quiet --file ops/mongo/controles-apres-1e.js > ~/sauvegardes/controles-apres-1e.txt
//
// Comptages seulement, aucun code ni libellé. Lignes au format « clé : nombre ».
// Attendus : les lignes marquées (attendu 0) valent 0 ; les autres sont égales aux lignes du rapport à
// blanc 1e indiquées entre crochets (cas laissés en attente, à trancher à l'écran « Cas à trancher »
// du catalogue, ou références qui ne doivent pas bouger).

const existe = c => db.getCollectionNames().includes(c);
const ligne = (cle, n) => print(`${cle} : ${n}`);
const idTexte = v => (v && v._bsontype === 'ObjectId') ? v.toHexString() : String(v);
const sansArticle = { articleId: { $not: { $type: 'string' } } };
const ouverts = (nature, motif) => db.rapprochements.countDocuments({ nature, motif, statut: 'A_TRAITER' });

// 1. Renommage et archivage (0039, 0042)
ligne('collectionStockv2ProduitsRestante (attendu 0)', existe('stockv2_produits') ? 1 : 0);
ligne('collectionProduitsRestante (attendu 0)', existe('produits') ? 1 : 0);

// 2. Familles (0040)
ligne('articlesSansFamille [0040 TYPE_INCONNU]', db.articles.countDocuments({ famille: { $in: [null] } }));
ligne('reclassementsProposes [0040 RECLASSEMENT_PROPOSE]', ouverts('ARTICLE_FAMILLE', 'RECLASSEMENT_PROPOSE'));

// 3. Ancien catalogue (0041)
ligne('produitsOrphelins [0041 ARTICLE_LEGACY_ORPHELIN]', ouverts('ARTICLE_LEGACY', 'ARTICLE_LEGACY_ORPHELIN'));
ligne('produitsAmbigus [0041 ARTICLE_LEGACY_AMBIGU]', ouverts('ARTICLE_LEGACY', 'ARTICLE_LEGACY_AMBIGU'));

// 4. Matières premières (0043)
const mp = db.production_chimie_matieres_premieres;
ligne('matieresAvecCodeNomOuUnite (attendu 0)', mp.countDocuments({ $or: [{ code: { $exists: true } },
  { nom: { $exists: true } }, { unite: { $exists: true } }] }));
ligne('matieresSansArticle [0043 enAttente]', mp.countDocuments(sansArticle));
ligne('indexCodeUniqueMatieres (attendu 0)', existe('production_chimie_matieres_premieres')
  ? mp.getIndexes().filter(i => i.name === 'code_unique').length : 0);

// 5. Produits phyto (0044)
ligne('produitsPhytoSansArticle [0044 enAttente]', existe('produits_phyto') ? db.produits_phyto.countDocuments(sansArticle) : 0);
ligne('unitesPhytoAConfirmer [0044 UNITE_A_CONFIRMER]', ouverts('ARTICLE_PHYTO', 'UNITE_A_CONFIRMER'));

// 6. Parc matériel (0045)
ligne('unitesMaterielSansArticle [0045 unitesSansArticle]', existe('terrain_materiel') ? db.terrain_materiel.countDocuments(sansArticle) : 0);
ligne('groupesMaterielARegrouper [0045 MATERIEL_A_REGROUPER]', ouverts('ARTICLE_MATERIEL', 'MATERIEL_A_REGROUPER'));

// 7. Magasins de départ (0046)
ligne('magasinsDeDepartManquants (attendu 0)', ['MAG-CENTRAL', 'MAG-ATELIER']
  .filter(c => !existe('magasins') || db.magasins.countDocuments({ code: c }) === 0).length);

// 8. Valeur du stock et soldes chimie inchangés
{
  const prix = new Map(db.articles.find({}, { prixUnitaire: 1 }).toArray().map(a => [idTexte(a._id), a.prixUnitaire || 0]));
  const quantites = new Map();
  db.stockv2_etats_stock.find({}, { produitId: 1, quantite: 1 }).forEach(s => {
    const p = idTexte(s.produitId);
    quantites.set(p, (quantites.get(p) || 0) + (s.quantite || 0));
  });
  let valeur = 0;
  quantites.forEach((q, p) => { if (q !== 0 && prix.has(p)) valeur += Math.round(q * prix.get(p)); });
  ligne('valeurStock [avant valeurStock]', valeur);
  const solde = mp.find({}, { quantiteEnStock: 1 }).toArray().reduce((s, m) => s + (m.quantiteEnStock || 0), 0);
  ligne('soldeChimieMilliemes [avant soldeChimieMilliemes]', Math.round(solde * 1000));
}
print('Fin des contrôles 1e (lecture seule, aucun code ni libellé affiché).');

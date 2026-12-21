package com.example.Pointage_Cleanic.paie;

import com.example.Pointage_Cleanic.Dto.rh.BulletinPaieDto;
import com.example.Pointage_Cleanic.Enum.rh.StatutBulletin;
import com.example.Pointage_Cleanic.Enum.rh.StatutDossierEmploye;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.rh.BulletinPaie;
import com.example.Pointage_Cleanic.entities.rh.CategorieProfessionnelle;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.entities.rh.PrimeCategorie;
import com.example.Pointage_Cleanic.entities.rh.VersionGrille;
import com.example.Pointage_Cleanic.services.rh.BulletinPaieService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Critère 4 de 1f (grille datée ; les taux datés de la paie : {@code services.rh.BulletinPeriodeIT}) : un bulletin d'un mois passé prend le salaire de base, les primes
 * et les indemnités de la version en vigueur ce mois-là, et fige la date d'effet appliquée ; un
 * bulletin déjà calculé n'est pas touché par une version ultérieure.
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
class BulletinGrilleDateeIT extends MongoTestContainer {

    private static final String CODE = "BPER-GRILLE";
    private static final String MATRICULE = "BPER-001";

    @Autowired private BulletinPaieService bulletins;
    @Autowired private MongoTemplate mongoTemplate;

    private String employeId;

    @AfterEach
    void nettoyer() {
        mongoTemplate.remove(new Query(Criteria.where("code").is(CODE)), CategorieProfessionnelle.class);
        mongoTemplate.remove(new Query(Criteria.where("matricule").is(MATRICULE)), BulletinPaie.class);
        mongoTemplate.remove(new Query(Criteria.where("matricule").is(MATRICULE)), DossierEmploye.class);
    }

    @BeforeEach
    void preparer() {
        nettoyer();
        employeId = mongoTemplate.insert(DossierEmploye.builder().matricule(MATRICULE).nom("Sarr").prenom("Fatou")
                .departement("Administration").statut(StatutDossierEmploye.ACTIF)
                .dateEmbauche(LocalDate.of(2020, 1, 1)).joursTravail("LUN_VEN").build()).getId();
        mongoTemplate.insert(CategorieProfessionnelle.builder().code(CODE).libelle("Grille datée").actif(true)
                .versions(new ArrayList<>(List.of(
                        version(1, LocalDate.of(2000, 1, 1), 200_000L, 10_000L),
                        version(2, LocalDate.of(2026, 9, 1), 260_000L, 15_000L))))
                .build());
    }

    @Test
    void un_bulletin_d_un_mois_passe_prend_le_salaire_de_ce_mois() {
        BulletinPaieDto aout = bulletins.calculerEtSauvegarder(employeId, CODE, 8, 2026);
        BulletinPaieDto octobre = bulletins.calculerEtSauvegarder(employeId, CODE, 10, 2026);
        BulletinPaieDto septembre = bulletins.calculerEtSauvegarder(employeId, CODE, 9, 2026);

        assertThat(base(aout)).as("août : version de 2000").isEqualTo(200_000L);
        assertThat(aout.getGrilleDateEffet()).isEqualTo(LocalDate.of(2000, 1, 1));
        assertThat(prime(aout)).isEqualTo(10_000L);
        assertThat(base(septembre)).as("septembre : la version prend effet le 1er").isEqualTo(260_000L);
        assertThat(septembre.getGrilleDateEffet()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(base(octobre)).isEqualTo(260_000L);
        assertThat(prime(octobre)).isEqualTo(15_000L);
    }

    @Test
    void un_bulletin_calcule_n_est_pas_touche_par_une_version_ulterieure() {
        BulletinPaieDto juillet = bulletins.calculerEtSauvegarder(employeId, CODE, 7, 2026);
        mongoTemplate.updateFirst(new Query(Criteria.where("id").is(juillet.getId())),
                new org.springframework.data.mongodb.core.query.Update().set("statut", StatutBulletin.VALIDE), BulletinPaie.class);

        CategorieProfessionnelle g = mongoTemplate.findOne(new Query(Criteria.where("code").is(CODE)), CategorieProfessionnelle.class);
        g.getVersions().add(version(3, LocalDate.of(2026, 7, 1), 999_000L, 0L));
        mongoTemplate.save(g);

        BulletinPaie relu = mongoTemplate.findById(juillet.getId(), BulletinPaie.class);
        assertThat(relu.getGrilleDateEffet()).isEqualTo(LocalDate.of(2000, 1, 1));
        assertThat(relu.getLignes().get(0).getBase()).as("historique figé").isEqualTo(200_000L);
    }

    @Test
    void grille_sans_version_au_mois_ou_desactivee_refusee() {
        assertThatThrownBy(() -> bulletins.calculerEtSauvegarder(employeId, CODE, 12, 1999))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Aucune version");
        mongoTemplate.updateFirst(new Query(Criteria.where("code").is(CODE)),
                new org.springframework.data.mongodb.core.query.Update().set("actif", false), CategorieProfessionnelle.class);
        assertThatThrownBy(() -> bulletins.calculerEtSauvegarder(employeId, CODE, 8, 2026))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("désactivée");
    }

    private static VersionGrille version(int numero, LocalDate dateEffet, long salaire, long prime) {
        return VersionGrille.builder().numero(numero).dateEffet(dateEffet).salaireBase(salaire)
                .primes(new ArrayList<>(List.of(PrimeCategorie.builder().libelle("Transport").montant(prime).build())))
                .origine("MIGRATION").motif("Jeu d'essai du critère 4").build();
    }

    private static long base(BulletinPaieDto b) {
        return b.getLignes().get(0).getBase();
    }

    private static long prime(BulletinPaieDto b) {
        return b.getLignes().stream().filter(l -> "Transport".equals(l.getLibelle())).findFirst().orElseThrow().getMontantSalarial();
    }
}

package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.Enum.parametres.OrigineVersion;
import com.example.Pointage_Cleanic.Enum.rh.StatutBulletin;
import com.example.Pointage_Cleanic.entities.parametres.Parametre;
import com.example.Pointage_Cleanic.entities.rh.BulletinPaie;
import com.example.Pointage_Cleanic.entities.rh.PeriodePaie;
import com.example.Pointage_Cleanic.migrations.EcrivainParametresMigration;
import com.example.Pointage_Cleanic.security.SecuriteITBase;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Paie;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Paie lue sur la période du bulletin (lot 1 / 1c, D7, CDC §5.7) et verrou de la période :
 * <ul>
 *   <li>deux versions (mars, avril) : le bulletin de mars, recalculé « en avril », garde les taux
 *       de mars ; celui d'avril prend les nouveaux ;</li>
 *   <li>une version au 1er du mois en cours est acceptée tant qu'aucun bulletin du mois n'est
 *       validé, refusée (422 {@code DATE_EFFET_PASSEE}) dès qu'un bulletin l'est ; un mois passé et
 *       une date qui n'est pas un 1er sont toujours refusés.</li>
 * </ul>
 */
class BulletinPeriodeIT extends SecuriteITBase {

    @Autowired private ParametresPaieService service;
    @Autowired private ParametreService parametres;
    @Autowired private EcrivainParametresMigration ecrivain;

    private YearMonth moisCourant;

    @BeforeEach
    void preparer() {
        moisCourant = YearMonth.from(parametres.aujourdhui());
        nettoyer();
    }

    @AfterEach
    void nettoyer() {
        mongoTemplate.remove(Query.query(Criteria.where("cle").is(Paie.TAUX_IPRES_GENERAL_SALARIE)
                .and("dateEffet").gt(EcrivainParametresMigration.DEBUT_HISTORIQUE)), Parametre.class);
        mongoTemplate.remove(Query.query(Criteria.where("matricule").is("PERIODE-IT")), BulletinPaie.class);
        parametres.invalider(Paie.TAUX_IPRES_GENERAL_SALARIE);
    }

    @Test
    void le_bulletin_de_mars_recalcule_en_avril_garde_les_taux_de_mars() {
        ecrivain.ecrire(Paie.TAUX_IPRES_GENERAL_SALARIE, 0.056, LocalDate.of(2025, 3, 1), OrigineVersion.MIGRATION, "mars");
        ecrivain.ecrire(Paie.TAUX_IPRES_GENERAL_SALARIE, 0.06, LocalDate.of(2025, 4, 1), OrigineVersion.MIGRATION, "avril");

        // CalculPaieService.orchestrer lit pourPeriode(YearMonth.of(annee, mois)) (CalculPaieOrchestrerTest).
        assertThat(service.pourPeriode(YearMonth.of(2025, 3)).getTauxIpresGeneralSalarie()).isEqualTo(0.056);
        assertThat(service.pourPeriode(YearMonth.of(2025, 4)).getTauxIpresGeneralSalarie()).isEqualTo(0.06);
        // Recalculé plus tard : la date du calcul n'intervient pas, seule la période compte.
        assertThat(service.pourPeriode(YearMonth.of(2025, 3)).getTauxIpresGeneralSalarie()).isEqualTo(0.056);
    }

    private String corps(LocalDate date) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "valeurs", Map.of("tauxIpresGeneralSalarie", 0.058),
                "dateEffet", date.toString(), "motif", "Nouveau taux légal IPRES"));
    }

    @Test
    void mois_en_cours_accepte_sans_bulletin_valide() throws Exception {
        mockMvc.perform(avec(put("/api/paie/parametres"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(corps(moisCourant.atDay(1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tauxIpresGeneralSalarie").value(0.058));
    }

    @Test
    void mois_en_cours_refuse_des_qu_un_bulletin_du_mois_est_valide() throws Exception {
        BulletinPaie b = new BulletinPaie();
        b.setMatricule("PERIODE-IT");
        b.setPeriode(new PeriodePaie(moisCourant.getMonthValue(), moisCourant.getYear()));
        b.setStatut(StatutBulletin.VALIDE);
        mongoTemplate.save(b);

        mockMvc.perform(avec(put("/api/paie/parametres"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(corps(moisCourant.atDay(1))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("DATE_EFFET_PASSEE"));
        // Le mois suivant reste possible.
        mockMvc.perform(avec(put("/api/paie/parametres"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(corps(moisCourant.plusMonths(1).atDay(1))))
                .andExpect(status().isOk());
    }

    @Test
    void mois_passe_ou_jour_autre_que_le_premier_toujours_refuses() throws Exception {
        mockMvc.perform(avec(put("/api/paie/parametres"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(corps(moisCourant.minusMonths(1).atDay(1))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("DATE_EFFET_PASSEE"));
        mockMvc.perform(avec(put("/api/paie/parametres"), jetonSuperAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content(corps(moisCourant.plusMonths(1).atDay(15))))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void saisie_reservee_au_super_admin() throws Exception {
        mockMvc.perform(avec(put("/api/paie/parametres"),
                        jetonAvec("{\"rh\":{\"calculBulletin\":true}}"))
                        .contentType(MediaType.APPLICATION_JSON).content(corps(moisCourant.plusMonths(1).atDay(1))))
                .andExpect(status().isForbidden());
    }
}

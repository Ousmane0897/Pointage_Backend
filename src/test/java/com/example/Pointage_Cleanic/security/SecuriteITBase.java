package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.NatureProfil;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.config.MongoTestContainer;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.migrations.ConversionDroitsAvant1g;
import com.example.Pointage_Cleanic.repositories.comptes.ProfilRepository;
import com.example.Pointage_Cleanic.security.droits.CatalogueDroits;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Base des tests de sécurité <b>avec la chaîne de filtres réelle</b> ({@code SecurityConfig} +
 * {@code JwtRequestFilter}), contrairement aux slices {@code @WebMvcTest(addFilters = false)}.
 *
 * <p>Depuis 1g, les comptes sont des documents {@code comptes} avec des profils à niveaux, et les
 * jetons sont de vrais JWT signés par {@link JwtUtil}. Les aides du lot 0 restent :
 * {@link #jetonUtilisateur} et {@link #jetonAvec} prennent des drapeaux au format d'avant 1g et
 * créent un profil par la <b>même conversion que la migration 0025</b>
 * ({@link ConversionDroitsAvant1g}) : un test du lot 0 vérifie donc aussi que la migration garde la
 * décision. {@link #jetonDirectrice()} : DIRECTION + ADMIN (le super-admin d'avant 1g).
 *
 * <p>Codes attendus : sans jeton → 401 ; jeton valide sans le droit → 403 ; jeton du profil
 * autorisé → 2xx (ou une erreur métier, jamais 401/403).
 */
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "spring.mail.port=25",
        "jwt.secret=test_secret_at_least_32_characters_long_xyz"
})
@AutoConfigureMockMvc
public abstract class SecuriteITBase extends MongoTestContainer {

    @Autowired protected MockMvc mockMvc;
    @Autowired protected MongoTemplate mongoTemplate;
    @Autowired protected JwtUtil jwtUtil;
    @Autowired protected ObjectMapper objectMapper;
    @Autowired protected ServiceDroits serviceDroits;
    @Autowired protected ProfilRepository profilRepository;
    @Autowired protected CatalogueDroits catalogue;

    @Autowired private com.example.Pointage_Cleanic.migrations.ProfilsDeDepartMigration profilsDeDepart;

    /** Certains tests de dépôt vident la base partagée : les profils de départ sont recréés au besoin. */
    @org.junit.jupiter.api.BeforeEach
    void profilsDeDepartPresents() {
        if (profilRepository.findByCode(Profil.DIRECTION).isEmpty()) {
            profilsDeDepart.executer();
        }
    }

    @AfterEach
    void nettoyerContexte() {
        SecurityContextHolder.clearContext();
    }

    // ─── Comptes de 1g ──────────────────────────────────────────────────────────────────────

    /** Compte de la Directrice : DIRECTION + ADMIN (le super-admin d'avant 1g). */
    protected String jetonDirectrice() {
        return jeton(compte("directrice.test@cleanic.sn", profil(Profil.DIRECTION), profil(Profil.ADMIN)));
    }

    /** Administrateur désigné : ADMIN seul. */
    protected String jetonAdmin() {
        return jeton(compte("admin.test@cleanic.sn", profil(Profil.ADMIN)));
    }

    /** Compte portant un profil de test aux niveaux et droits sensibles donnés. */
    protected String jetonCompte(String email, Map<String, NiveauDroit> droits, Set<DroitSensible> sensibles) {
        return jeton(compte(email, profilDeTest(droits, sensibles)));
    }

    /** Profil existant par son code (profils de départ : ChangeUnit 0024). */
    protected Profil profil(String code) {
        return profilRepository.findByCode(code).orElseThrow(() -> new IllegalStateException("Profil absent : " + code));
    }

    /** Profil de test (réutilisé s'il existe déjà avec les mêmes droits). */
    protected Profil profilDeTest(Map<String, NiveauDroit> droits, Set<DroitSensible> sensibles) {
        String code = "TEST-" + Integer.toHexString((droits + "|" + new java.util.TreeSet<>(sensibles)).hashCode());
        return profilRepository.findByCode(code).orElseGet(() -> profilRepository.save(Profil.builder()
                .code(code)
                .libelle(code)
                .nature(NatureProfil.METIER)
                .droits(Profil.versListe(droits))
                .droitsSensibles(sensibles.isEmpty() ? EnumSet.noneOf(DroitSensible.class) : EnumSet.copyOf(sensibles))
                .actif(true)
                .origine(Profil.ORIGINE_SAISIE)
                .creeLe(Instant.now())
                .build()));
    }

    /** Crée (ou remplace) un compte actif avec ces profils ; vide le cache des droits. */
    protected Compte compte(String email, Profil... profils) {
        supprimerCompte(email);
        List<String> ids = new ArrayList<>();
        for (Profil p : profils) {
            ids.add(p.getId());
        }
        Compte c = mongoTemplate.save(Compte.builder()
                .type(TypeCompte.INTERNE)
                .modeConnexion(ModeConnexion.MOT_DE_PASSE)
                .identifiants(new Compte.Identifiants(Compte.normaliserEmail(email), null))
                .prenom("Test")
                .nom("Compte")
                .motDePasseHash("x")
                .profilIds(ids)
                .perimetre(new Compte.Perimetre())
                .actif(true)
                .mustChangePassword(false)
                .creeLe(Instant.now())
                .build());
        serviceDroits.invaliderTout();
        return c;
    }

    protected String jeton(Compte compte) {
        return jwtUtil.jetonAcces(compte);
    }

    // ─── Aides du lot 0 (drapeaux d'avant 1g, convertis comme la migration 0025) ─────────────

    /** Compte d'avant 1g avec ce rôle et sans drapeau ({@code SUPERADMIN} : la Directrice). */
    protected String jetonLogin(String email, String role) {
        if ("SUPERADMIN".equalsIgnoreCase(role)) {
            return jeton(compte(email, profil(Profil.DIRECTION), profil(Profil.ADMIN)));
        }
        return jetonUtilisateur(email, role, null, true);
    }

    /** Le super-admin d'avant 1g est le compte de la Directrice : DIRECTION + ADMIN. */
    protected String jetonSuperAdmin() {
        return jetonDirectrice();
    }

    /**
     * Compte au format d'avant 1g (rôle et drapeaux), converti par la règle de la migration 0025.
     *
     * @param modulesJson drapeaux au format JSON de {@code modulesAutorises}, ex.
     *                    {@code {"stock":{"catalogue":true}}} ; {@code null} = aucun module
     */
    protected String jetonUtilisateur(String email, String role, String modulesJson, boolean actif) {
        ConversionDroitsAvant1g.Resultat r = ConversionDroitsAvant1g.convertir(role,
                modulesJson == null ? null : Document.parse(modulesJson), catalogue);
        Compte c = r.niveaux().isEmpty() && r.sensibles().isEmpty()
                ? compte(email)
                : compte(email, profilDeTest(r.niveaux(), r.sensibles()));
        if (!actif) {
            c.setActif(false);
            c = mongoTemplate.save(c);
            serviceDroits.invaliderTout();
        }
        return jeton(c);
    }

    /** Compte actif, rôle sans privilège particulier, avec les drapeaux donnés. */
    protected String jetonAvec(String modulesJson) {
        return jetonUtilisateur("drapeaux.test@cleanic.sn", "SUPERVISEUR", modulesJson, true);
    }

    /** Compte actif sans aucun droit. */
    protected String jetonSansDroit() {
        return jetonUtilisateur("sans.droit.test@cleanic.sn", "SUPERVISEUR", null, true);
    }

    protected MockHttpServletRequestBuilder avec(MockHttpServletRequestBuilder req, String jeton) {
        return req.header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton);
    }

    /**
     * Les trois cas exigés pour une route protégée par drapeau :
     * <ol>
     *   <li>sans jeton → 401 ;</li>
     *   <li>jeton d'un compte sans aucun droit, puis de chaque profil {@code refuses} → 403 ;</li>
     *   <li>jeton du profil {@code autorise} → ni 401 ni 403.</li>
     * </ol>
     */
    protected void verifierAcces(java.util.function.Supplier<MockHttpServletRequestBuilder> requete,
                                 String autorise, String... refuses) throws Exception {
        String libelle = requete.get().buildRequest(new org.springframework.mock.web.MockServletContext()).getRequestURI();
        mockMvc.perform(requete.get())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
        mockMvc.perform(avec(requete.get(), jetonSansDroit()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        for (String refuse : refuses) {
            int statut = mockMvc.perform(avec(requete.get(), jetonAvec(refuse))).andReturn().getResponse().getStatus();
            org.assertj.core.api.Assertions.assertThat(statut).as(libelle + " avec " + refuse).isEqualTo(403);
        }
        int statut = mockMvc.perform(avec(requete.get(), jetonAvec(autorise))).andReturn().getResponse().getStatus();
        org.assertj.core.api.Assertions.assertThat(statut).as(libelle + " avec " + autorise).isNotIn(401, 403);
    }

    protected void supprimerCompte(String email) {
        mongoTemplate.remove(new Query(Criteria.where("identifiants.email").is(Compte.normaliserEmail(email))), Compte.class);
        serviceDroits.invaliderTout();
    }
}

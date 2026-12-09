package com.example.Pointage_Cleanic.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Exporte le contrat OpenAPI de l'API (lot 1 / 1g) pour le client TypeScript généré du front
 * ({@code ng-openapi-gen}, {@code npm run api:generate}).
 *
 * <p>Écrit {@code build/openapi/pointic-api.json} et, si le dépôt front est cloné à côté du
 * backend ({@code ../pointage-agents}), {@code ../pointage-agents/openapi/pointic-api.json}, où il
 * est versionné. Clés triées et indentation fixe : un contrat inchangé donne un fichier identique,
 * et la CI du front échoue si le client généré n'est pas à jour.
 *
 * <p>La documentation n'est servie que hors prod ({@code ProfilProdSecuriteIT}).
 */
class ContratOpenApiExportIT extends SecuriteITBase {

    static final Path SORTIE_BUILD = Path.of("build/openapi/pointic-api.json");
    static final Path DEPOT_FRONT = Path.of("../pointage-agents");
    static final Path SORTIE_FRONT = DEPOT_FRONT.resolve("openapi/pointic-api.json");

    @Test
    void exporter_le_contrat_openapi() throws Exception {
        String brut = mockMvc.perform(get("/v3/api-docs"))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        ObjectMapper mapper = new ObjectMapper()
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                .enable(SerializationFeature.INDENT_OUTPUT);
        @SuppressWarnings("unchecked")
        Map<String, Object> contrat = mapper.readValue(brut, Map.class);
        assertThat(contrat).containsKeys("openapi", "paths", "components");

        // Le serveur décrit est celui de la requête de test : retiré pour un contrat stable.
        contrat.remove("servers");
        String json = mapper.writeValueAsString(contrat).replace("\r\n", "\n") + "\n";

        Files.createDirectories(SORTIE_BUILD.getParent());
        Files.writeString(SORTIE_BUILD, json);
        if (Files.isDirectory(DEPOT_FRONT.resolve("src"))) {
            Files.createDirectories(SORTIE_FRONT.getParent());
            Files.writeString(SORTIE_FRONT, json);
        }
    }
}

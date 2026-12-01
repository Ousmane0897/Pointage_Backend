package com.example.Pointage_Cleanic.configurations;

import com.example.Pointage_Cleanic.security.Droits;
import com.example.Pointage_Cleanic.security.masquage.MasquageSensible;
import com.example.Pointage_Cleanic.security.masquage.MasquageSerialisationModule;
import org.springframework.beans.factory.ObjectProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jdk8.Jdk8Module;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class JacksonConfig {

    @Bean
    @Primary
    public ObjectMapper objectMapper(ObjectProvider<Droits> droits) {
        ObjectMapper mapper = new ObjectMapper();
        // Masquage des champs @Sensible selon les droits du compte (lot 1 / 1g, D9).
        mapper.registerModule(new MasquageSerialisationModule(new MasquageSensible(droits::getIfAvailable)));

        mapper.registerModule(new JavaTimeModule()); // Instant, LocalDate...
        mapper.registerModule(new Jdk8Module());     // Optional, etc.

        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        return mapper;
    }
}


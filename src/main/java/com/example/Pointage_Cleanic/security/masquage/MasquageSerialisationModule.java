package com.example.Pointage_Cleanic.security.masquage;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.PropertyName;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Masquage des champs {@code @Sensible} dans les réponses JSON (lot 1 / 1g, D9) : pour un compte
 * qui n'a pas le droit, la valeur est écrite {@code null} et l'objet reçoit une propriété
 * {@code "_masques": ["salaireBase", …]}, que le front affiche « masqué ». Enregistré sur
 * l'{@code ObjectMapper} principal ({@code JacksonConfig}).
 */
public class MasquageSerialisationModule extends SimpleModule {

    public static final String PROPRIETE_MASQUES = "_masques";

    public MasquageSerialisationModule(MasquageSensible masquage) {
        super("MasquageSensible");
        setSerializerModifier(new BeanSerializerModifier() {
            @Override
            public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription description,
                                                             List<BeanPropertyWriter> proprietes) {
                Map<String, DroitSensible[]> sensibles = MasquageSensible.champsSensibles(description.getBeanClass());
                if (sensibles.isEmpty() || proprietes.isEmpty()) {
                    return proprietes;
                }
                List<BeanPropertyWriter> l = new ArrayList<>(proprietes.size() + 1);
                for (BeanPropertyWriter w : proprietes) {
                    DroitSensible[] requis = sensibles.get(w.getName());
                    l.add(requis == null ? w : new Masquant(w, requis, masquage));
                }
                l.add(new Masques(proprietes.get(0), masquage));
                return l;
            }
        });
    }

    /** Écrit {@code null} à la place d'une valeur que le compte ne doit pas voir. */
    static final class Masquant extends BeanPropertyWriter {
        private final DroitSensible[] requis;
        private final transient MasquageSensible masquage;

        Masquant(BeanPropertyWriter base, DroitSensible[] requis, MasquageSensible masquage) {
            super(base);
            this.requis = requis;
            this.masquage = masquage;
        }

        @Override
        public void serializeAsField(Object bean, JsonGenerator gen, SerializerProvider prov) throws Exception {
            if (masquage.visible(bean, requis)) {
                super.serializeAsField(bean, gen, prov);
            } else {
                gen.writeNullField(getName());
            }
        }
    }

    /** Propriété virtuelle {@code _masques}, écrite seulement si au moins un champ est masqué. */
    static final class Masques extends BeanPropertyWriter {
        private final transient MasquageSensible masquage;

        Masques(BeanPropertyWriter base, MasquageSensible masquage) {
            super(base, PropertyName.construct(PROPRIETE_MASQUES));
            this.masquage = masquage;
        }

        @Override
        public void serializeAsField(Object bean, JsonGenerator gen, SerializerProvider prov) throws Exception {
            List<String> masques = masquage.masques(bean);
            if (masques.isEmpty()) {
                return;
            }
            gen.writeArrayFieldStart(PROPRIETE_MASQUES);
            for (String m : masques) {
                gen.writeString(m);
            }
            gen.writeEndArray();
        }
    }
}

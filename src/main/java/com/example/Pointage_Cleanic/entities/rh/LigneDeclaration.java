package com.example.Pointage_Cleanic.entities.rh;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.security.Sensible;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LigneDeclaration {

    private String employeId;
    private String matricule;
    private String nom;
    private String prenom;
    @Sensible(DroitSensible.SALAIRES)
    private String numeroIpres;
    @Sensible(DroitSensible.SALAIRES)
    private String numeroCss;

    @Sensible(DroitSensible.SALAIRES)
    private Long brutImposable;
    @Sensible(DroitSensible.SALAIRES)
    private Long assietteIpres;
    @Sensible(DroitSensible.SALAIRES)
    private Long cotisationIpresSalarie;
    @Sensible(DroitSensible.SALAIRES)
    private Long cotisationIpresEmployeur;
    @Sensible(DroitSensible.SALAIRES)
    private Long assietteCss;
    @Sensible(DroitSensible.SALAIRES)
    private Long cotisationCssSalarie;
    @Sensible(DroitSensible.SALAIRES)
    private Long cotisationCssEmployeur;
    @Sensible(DroitSensible.SALAIRES)
    private Long impotRevenu;
    @Sensible(DroitSensible.SALAIRES)
    private Long trimf;

    private Integer joursTravailles;
}
// Top-level build file where you can add configuration options common to all sub-projects/modules.
buildscript {
    configurations.all {
        resolutionStrategy {
            // CVE-2026-53914 (GHSA-r937-wjx7-w2jp): AGP 9.5.3 trae KGP 2.2.10,
            // afectado por deserialización insegura en la caché de build.
            // Se fuerza 2.4.21 (versión estable que corrige). Cuando AGP 9.6
            // estable esté disponible, este bloque se puede eliminar y subir AGP.
            force("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.ksp) apply false
}

package com.videomax.student;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "com.videomax.student", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {
    @ArchTest
    static final ArchRule layers = layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .withOptionalLayers(true)
            .layer("domain").definedBy("..student.domain..")
            .layer("application").definedBy("..student.application..")
            .layer("infrastructure").definedBy("..student.infrastructure..")
            .layer("bootstrap").definedBy("..student.bootstrap..")
            .whereLayer("bootstrap").mayNotBeAccessedByAnyLayer()
            .whereLayer("infrastructure").mayOnlyBeAccessedByLayers("bootstrap")
            .whereLayer("application").mayOnlyBeAccessedByLayers("infrastructure", "bootstrap")
            .whereLayer("domain").mayOnlyBeAccessedByLayers("application", "infrastructure", "bootstrap");

    @ArchTest
    static final ArchRule domainIsPureJava = noClasses()
            .that().resideInAPackage("..student.domain..")
            .should().dependOnClassesThat()
            .resideOutsideOfPackages("java..", "..student.domain..");

    @ArchTest
    static final ArchRule applicationIsFrameworkFree = noClasses()
            .that().resideInAPackage("..student.application..")
            .should().dependOnClassesThat()
            .resideOutsideOfPackages("java..", "..student.domain..", "..student.application..");

    @ArchTest
    static final ArchRule featuresHaveNoCycles = slices()
            .matching("..student.domain.(*)..")
            .should().beFreeOfCycles()
            .allowEmptyShould(true);
}

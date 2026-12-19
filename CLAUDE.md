# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Talend components to exchange data with SAP Hybris via the Hybris Admin Console (FlexibleSearch, Impex import/export, scripts).
User-facing behaviour and parameters are described in `README.md` and the manuals in `doc/`.

## Build

```bash
mvn clean install                      # test, assemble component(s), copy them to ${custom_component_folder}
mvn test -Dtest=SomeTest#someMethod   # single test class or method
```

Java 17 (`release` in the compiler plugin; needs Talend 8 or Talaxie); `cimt-talendcomp-maven-plugin` 5.0: the components are assembled in the phase `install`, `mvn package` only builds the jar. `custom_component_folder` is defined in `~/.m2/settings.xml`.
These tests reference local paths, servers or credentials on the author's machine and will likely fail elsewhere: `TestImpexExportRunner`, `TestImpexImportRunner`. Use `-DskipTests` when they are unavailable. The other tests need no server: `-Dtest='TestTypeUtil,TestTemplates,TestFlexibleSearchGenerated,TestImpexImportError'`; `TestFlexibleSearchGenerated` runs the generated job code against a local HTTP server which answers like the HAC.

## Structure

- `src/main/java` (`de.jlo.talendcomp.hac`): the runtime library. Generated job code calls these classes by fully qualified name.
- `src/main/components/<Name>/`: `<Name>_java.xml` (descriptor), `*.javajet` (code-generation templates), `<Name>_messages.properties` (labels, `LONG_NAME` required) and the icon. A parameter change usually touches all three plus the library.
- Components: tSAPHybrisHacFlexibleSearch, tSAPHybrisHacImpexImport, tSAPHybrisHacImpexExport, tSAPHybrisHacImpexImportErrors, tSAPHybrisHacExecuteScript. Each has its own plugin `<execution>` in `pom.xml`.
  Only tSAPHybrisHacFlexibleSearch, tSAPHybrisHacImpexImport, tSAPHybrisHacImpexExport, tSAPHybrisHacExecuteScript bundle the jars; the others set `noJars` and need a jar-bundling component in the same job.
- Generated at `install`, do not hand-edit: the `<IMPORTS>` block and HEADER `VERSION`/`RELEASE_DATE` in `_java.xml`, and jars in the component folders. Bump the version in `pom.xml`.

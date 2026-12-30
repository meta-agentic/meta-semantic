# meta-semantic

[![CI](https://github.com/meta-agentic/meta-semantic/actions/workflows/ci.yml/badge.svg)](https://github.com/meta-agentic/meta-semantic/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/maven-central/v/ai.meta-agentic/meta-semantic-processor?label=Maven%20Central)](https://central.sonatype.com/artifact/ai.meta-agentic/meta-semantic-processor)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Java](https://img.shields.io/badge/Java-17%2B-orange.svg)](#requirements)

Annotate your Java types and get an OWL model of them when you compile.

meta-semantic is a JSR 269 annotation processor. You put a base IRI of your own on a package and map your types and fields to concepts and properties. At compile time the processor writes:

- `META-INF/semantic/tbox.ttl`: the model, in Turtle. It holds OWL classes, properties with their domains and ranges, subclass and disjointness axioms from your type hierarchy, and enum constants as named individuals.
- `META-INF/semantic/binding.json`: which Java type and field stand for which concept and property, for tools that turn your objects into facts at run time.

A wrong annotation is a compile error that says what to change.

At run time, `meta-semantic-core` turns your objects into facts (RDF) under instance addresses of your own, in a scope you choose. There is no server, no container and no framework, and every address is yours.

> **Status:** the first version, `0.1.0`, is on Maven Central. While the version is `0.x`, the API may change between minor versions.

## Quick start

Add the annotations to your project, and the processor to the compiler:

```xml
<dependency>
  <groupId>ai.meta-agentic</groupId>
  <artifactId>meta-semantic-annotations</artifactId>
  <version>${meta-semantic.version}</version>
</dependency>
```

```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-compiler-plugin</artifactId>
  <configuration>
    <annotationProcessorPaths>
      <path>
        <groupId>ai.meta-agentic</groupId>
        <artifactId>meta-semantic-processor</artifactId>
        <version>${meta-semantic.version}</version>
      </path>
    </annotationProcessorPaths>
  </configuration>
</plugin>
```

Declare your base IRI once, in `package-info.java`:

```java
@SemanticModel(baseIri = "https://example.org/library#")
package org.example.library;

import ai.metaagentic.semantic.annotation.SemanticModel;
```

Map your types and fields:

```java
package org.example.library;

import ai.metaagentic.semantic.annotation.*;

@OntologyMapping("Book")
public record Book(
        @SemanticId String isbn,
        @OntologyPropertyMapping("hasTitle") String title) { }

@OntologyMapping("Loan")
public record Loan(
        @SemanticId String id,
        @OntologyPropertyMapping("lendsBook") Book book,
        @OntologyPropertyMapping("hasState") LoanState state) { }

@OntologyMapping("LoanState")
public enum LoanState { OPEN, RETURNED }
```

Compile with `mvn compile`, then look in `target/classes/META-INF/semantic/`. `lendsBook` is an object property whose range is `Book`, because `Book` is mapped. `hasTitle` is a datatype property whose range is `xsd:string`. `OPEN` and `RETURNED` are the only individuals of `LoanState`.

## Turning objects into facts

Add the core:

```xml
<dependency>
  <groupId>ai.meta-agentic</groupId>
  <artifactId>meta-semantic-core</artifactId>
  <version>${meta-semantic.version}</version>
</dependency>
```

Make a mapper once, and hand it an object and a scope:

```java
ABoxMapper mapper = new ABoxMapper(
        new TBoxRegistry(new ClasspathBindingSource()),          // the binding the processor wrote
        new UnitVocabulary(),                                     // unit symbols to QUDT units
        InstanceIri.withBase("https://example.org/library/items/")); // instanceBase: required

Loan loan = new Loan("L-7", new Book("978-0", "Dune"), LoanState.OPEN);
String id = mapper.instanceId(loan).orElseThrow();               // "L-7", from @SemanticId
Model facts = mapper.mapToGraph(loan, new InstanceContext(Scope.of("branch-north"), id));
```

`facts` is an Apache Jena model. The loan is `https://example.org/library/items/branch-north/L-7`, a `Loan`, which `lendsBook` the instance `…/branch-north/978-0` and `hasState` the individual `LoanState_OPEN`.

- **The instance base** (`instanceBase`) is required. It must be an absolute `http` or `https` IRI ending in `/` or `#`. A missing one is refused with an error that names it.
- **The scope** is one or more segments you pass with every call, such as a branch, a customer of yours or a version. The same id in two scopes is two instances, so two owners' data never share an address.
- **Every segment and id is checked:** a blank one, one longer than 512 characters, a `.` or `..`, or text that is not well-formed Unicode is refused. Everything else is percent-encoded, so an id can hold `/`, `#` or spaces safely.

## Checking your model

`meta-semantic-check` reads the models the processor wrote and checks them with HermiT, a complete OWL 2 DL reasoner. Put it in **test scope** and add one test:

```xml
<dependency>
  <groupId>ai.meta-agentic</groupId>
  <artifactId>meta-semantic-check</artifactId>
  <version>${meta-semantic.version}</version>
  <scope>test</scope>
</dependency>
```

```java
import ai.metaagentic.semantic.check.ConsistencyCheck;
import ai.metaagentic.semantic.check.TBox;

class ConsistencyTest {
    @Test
    void theModelIsConsistent() {
        ConsistencyCheck.check(TBox.fromClasspath(getClass().getClassLoader())).assertPassed();
    }
}
```

`TBox.fromClasspath` finds every model on the class path, from your own classes and from your dependencies' jars, each with its base IRI. They are merged and checked together. The test fails with one line per violation, naming the class or property and the model it comes from. It fails when:

| Violation | Meaning |
|---|---|
| `INCONSISTENT` | The models together have no model at all. |
| `UNSATISFIABLE_CLASS` | A class can have no instance. |
| `UNSATISFIABLE_PROPERTY` | A property can never have a value. |
| `OUTSIDE_OWL2_DL`, `PUNNED_PROPERTY` | An axiom leaves OWL 2 DL, e.g. one IRI is both an object and a datatype property. |
| `DOMAIN_INTERSECTION` | Several domains are read as their intersection instead of their union. |
| `NO_RANGE` | A property has no range. |
| `SHARED_PROPERTY` | Two models declare one property. `hasDataLocator` is allowed; `ConsistencyCheck.create().allowSharedProperty(iri)` allows others. |
| `SUBTYPE_NOT_ENTAILED`, `OPEN_ENUM`, `BINDING_NAME` | The model disagrees with your Java types: a subtype it does not entail, an enum with too few individuals, or a nested type the runtime cannot find by name. |
| `NOT_OWL` | A model the OWL API cannot read without repairing it. |

If the models are outside OWL 2 DL, the check reports why and does not reason on them, since a reasoner's answers are not guaranteed there (`reasoned()` is `false`). One exception: `xsd:date` and `xsd:time`, which the processor writes for `LocalDate` and `LocalTime`, are not in the OWL 2 datatype map. They are reasoned on as opaque datatypes and listed in `notes()`, not failed.

`CheckReport` also lists what the reasoner inferred (`subsumptions()`, `equivalences()`) and gives everything as plain text (`text()`). To check models you load yourself, use `TBox.of(name, turtle)` or `TBox.fromDirectory(name, path)`.

**Licences.** HermiT is under LGPL-3.0, and the OWL API under LGPL-3.0 or Apache-2.0. They come with `meta-semantic-check` only: no other artifact brings them into your project, and a test in the build fails if one does. Keep the check in test scope, so that neither ships with your application.

## Asserting on models and facts

From version `0.2.0`, `meta-semantic-assertj` gives your tests an `assertThat` for the generated model, for facts and for the check's report. It is built on [AssertJ](https://assertj.github.io/doc/) and belongs in **test scope**:

```xml
<dependency>
  <groupId>ai.meta-agentic</groupId>
  <artifactId>meta-semantic-assertj</artifactId>
  <version>${meta-semantic.version}</version>
  <scope>test</scope>
</dependency>
```

```java
import static ai.metaagentic.semantic.assertj.SemanticAssertions.assertThat;
import static ai.metaagentic.semantic.assertj.SemanticAssertions.generatedModel;

String library = "https://example.org/library#";
String branch = "https://example.org/library/items/branch-north/";

Model model = generatedModel(getClass().getClassLoader());       // what the processor wrote
assertThat(model).declaresClass(library + "Book");
assertThat(model).objectProperty(library + "lendsBook")
        .hasDomain(library + "Loan").hasRange(library + "Book");

assertThat(facts).instance(branch + "L-7")                        // what the mapper returned
        .isA(library + "Loan")
        .pointsTo(library + "lendsBook", branch + "978-0");
```

- **Graphs are compared, not text.** Order, prefixes and formatting do not matter. `isIsomorphicTo(other)` compares two whole graphs.
- **Only what is stated counts.** The assertions do not reason: a `Novel` below `Book` is not a `Book` unless the graph says so.
- **A domain or range is matched exactly.** Several names mean their union: `hasRange(book, film)`.
- **Values:** `hasValue` takes a text, a number or a boolean, and `hasValue(property, "2026-01-31", datatype)` any other datatype. Numbers are compared by value, but a decimal never equals a floating-point number, as in XSD.
- **A failure says what is there,** for example every range the property has, and not only that the expected one is missing.

The assertions on the check's report are in a class of their own and need `meta-semantic-check`, which you add yourself. Without it you get no reasoner:

```java
import static ai.metaagentic.semantic.assertj.CheckAssertions.assertThat;

assertThat(ConsistencyCheck.check(TBox.fromClasspath(getClass().getClassLoader()))).passed();
```

## The annotations

| Annotation | On | What it does |
|---|---|---|
| `@SemanticModel(baseIri)` | package | The base IRI for every concept and property declared in the package and its sub-packages. Your own address: any absolute `http` or `https` IRI that ends in `#` or `/`. |
| `@OntologyMapping("Concept")` | type | Maps a class, record, interface or enum to a concept. The name is a local name, never a full IRI. |
| `@OntologyPropertyMapping("property")` | field (a record component counts) | Maps a field to a property. Whether it's an object or a datatype property is worked out from the field's type, and can be stated with `kind`. `embedded = true` describes a value that has no id of its own as a part of its owner. |
| `@SemanticId` | field | The field or fields that identify an instance. |
| `@SemanticIgnore(reason = "…")` | type | Says a type is deliberately not a concept, for a coverage check that expects every type to be mapped or explained. |
| `@SemanticUnit("km")` | field | The unit of a quantity, as a symbol of the unit table (`V`, `km`, `deg`, `°C`…). The facts name the unit's QUDT IRI. |
| `@DataLocator` | field | The field holds a pointer to bulk data stored elsewhere, not the data. The model declares `hasDataLocator` under the base IRI of the type that has the field. |

Cross-vocabulary alignment, such as saying that your `Observation` is SOSA's, belongs in a separate alignment file and not in the annotations. A full IRI in `@OntologyMapping` is refused.

## Requirements

- Java 17 or later, to compile and to run the processor.
- Any build that runs JSR 269 processors. The examples use Maven.

## Building from source

```sh
mvn verify
```

## Contributing

Contributions are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md). A pull request needs the contributor licence agreement in [CLA.md](CLA.md) signed once; a bot asks for it on your first pull request.

## Security

Please report a vulnerability privately, as the [meta-agentic security policy](https://github.com/meta-agentic/.github/blob/main/SECURITY.md) describes, and not in a public issue.

## Licence

[Apache License 2.0](LICENSE). See [NOTICE](NOTICE).

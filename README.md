# meta-semantic

[![CI](https://github.com/meta-agentic/meta-semantic/actions/workflows/ci.yml/badge.svg)](https://github.com/meta-agentic/meta-semantic/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/maven-central/v/ai.meta-agentic/meta-semantic-processor?label=Maven%20Central)](https://central.sonatype.com/artifact/ai.meta-agentic/meta-semantic-processor)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Java](https://img.shields.io/badge/Java-17%2B-orange.svg)](#requirements)

Annotate your Java types and get an OWL model of them when you compile.

meta-semantic is a JSR 269 annotation processor. You put a base IRI of your own on a package and map your types and fields to concepts and properties. At compile time the processor writes:

- `META-INF/semantic/tbox.ttl`: the model, in Turtle. It holds OWL classes, properties with their domains and ranges, subclass and disjointness axioms from your type hierarchy, and enum constants as named individuals.
- `META-INF/semantic/binding.json`: which Java type and field stand for which concept and property, for tools that turn your objects into facts at run time.

A wrong annotation is a compile error that says what to change. There is no server, no framework and no runtime dependency, and the addresses are yours.

> **Status:** pre-release. The first `0.x` version is being prepared. Until then, the API may change.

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

## The annotations

| Annotation | On | What it does |
|---|---|---|
| `@SemanticModel(baseIri)` | package | The base IRI for every concept and property declared in the package and its sub-packages. Your own address: any absolute `http` or `https` IRI that ends in `#` or `/`. |
| `@OntologyMapping("Concept")` | type | Maps a class, record, interface or enum to a concept. The name is a local name, never a full IRI. |
| `@OntologyPropertyMapping("property")` | field (a record component counts) | Maps a field to a property. Whether it's an object or a datatype property is worked out from the field's type, and can be stated with `kind`. `embedded = true` describes a value that has no id of its own as a part of its owner. |
| `@SemanticId` | field | The field or fields that identify an instance. |
| `@SemanticIgnore(reason = "…")` | type | Says a type is deliberately not a concept, for a coverage check that expects every type to be mapped or explained. |
| `@SemanticUnit("unit")` | field | The QUDT unit of a quantity, recorded in the binding. |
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

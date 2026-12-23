# ANTARES - PEGASE-BACK

Microservice pegase-back.

## Table of Contents

- [Features](#features)
- [Requirements](#requirements)
- [Functional Description](#functional-description)
- [Technical Description](#technical-description)
- [Quick Start](#quick-strt)
- [Testing](#testing)a
- [API](#api)

**********************
### Features

This microservice is the Antares pegase-back engine.

Documentation : [contrôles des données RES](docs/controles-res.md).

Mapping translation (fr) -> (en):
* Zone , pays  -> area


*************
### Requirements

- An IDE with at least JDK 21 installed

*********************
### functional-Description
The main objective of PEGASE-BACK is to allow the user to load area, link, load, thermal.... data into a database in order to keep traceability and make the data re-usable.
this brick will then expose its data for the generation of studies.
*********************
### Technical Description

This application is made using JAVA language (version 21 or more recent) and uses SpringBoot framework.
The main dependencies are:
* Maven for the application build
* Lombok for automatic code generation
* Springboot for Spring web framework dependencies

The maven project is structured as follows:
- [controller] folder : API controllers for the frontend application
- [dto] folder : data transfer objects lightened for exposition to the frontend application
- [mapper] folder : mappers to transform entities objects in dto, and reciprocally
- [repository] folder : database interaction classes, using JpaRepository
    - [model] folder : data model entities, based on elasticsearch standard
- [service] folder : data exposition, connectivity and configuration services of the application
    - [model] folder : business model entities
    - [impl] folder : service interface implementation

************
### Quick start

#### Local installation

- Clone the project from GitLab to your computer, and import the project in your IDE
- Configure the environment variable SPRING_PROFILES_ACTIVE to "localhost" in your IDE.
- Add `--add-opens=java.base/java.nio=org.apache.arrow.memory.core,ALL-UNNAMED` as a VM argument in your IDE.
- Run the main application using localhost profile

************
### Testing

The tests are in the src/test/java folder. You can run them with JUnit.

************
### API

Swagger documentation :
* env local : [http://localhost:8093/swagger-ui/index.html](http://localhost:8093/swagger-ui/index.html)

For `POST /v1/trajectory/settings`, a `Custom` selection mode in the `General` sheet requires a
`MC scenario playlist` sheet with `Playlist year` and `Weight` headers and data starting on row 2.
Years must be unique positive integers no greater than `Number` in `General`. Empty weights are
stored as `NULL`; non-empty weights must be decimal numbers. The playlist is stored per trajectory
version and is not included in the study-generation JSON.

Playlist changes affect the checksum in Custom mode. The first reimport of a previously imported
Custom trajectory may therefore create a new version even if its file has not changed.

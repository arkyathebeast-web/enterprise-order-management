# Enterprise Order & Inventory Management Platform

## Purpose

This monorepo provides the foundation for an enterprise order and inventory management platform built as independent microservices.

## Technology Stack

- Java 17
- Spring Boot 3.5.x
- Spring MVC
- Spring Data JPA with Hibernate
- PostgreSQL 17
- Apache Kafka 4.1.1
- Maven
- Docker Compose for local infrastructure

## Microservices

1. `api-gateway` - External API entry point.
2. `auth-service` - Authentication and authorization.
3. `product-service` - Product catalog management.
4. `inventory-service` - Stock and inventory management.
5. `order-service` - Order processing.
6. `payment-service` - Payment processing.
7. `notification-service` - Event-driven notifications.

## Monorepo Architecture

The repository is a Maven multi-module project. The root POM manages common Spring Boot dependency management and lists all seven services as modules. Each service has an independent Maven POM and source/test layout while remaining buildable as part of the parent reactor.

## Local Infrastructure Prerequisites

- Java 17 JDK
- Maven 3.9 or newer
- Docker with Docker Compose
- PostgreSQL and Kafka use the configuration in `infrastructure/docker-compose.yml`

Start infrastructure from the repository root:

```shell
docker compose -f infrastructure/docker-compose.yml up -d
```

Stop infrastructure:

```shell
docker compose -f infrastructure/docker-compose.yml down
```

The PostgreSQL initialization script creates separate databases for the planned services.

## Maven

Validate the complete reactor from the repository root:

```shell
mvn validate
```

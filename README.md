# Spring Data DynamoDB

Spring Data DynamoDB brings the Spring Data programming model to Amazon DynamoDB, with first-class
support for **single-table design**: one physical table holding several item kinds, read back through
typed repositories and read-only secondary-index views.

It is deliberately **not an ORM**. DynamoDB is much closer to Cassandra's
`(partition key, clustering columns)` model than to a document store, and the API is shaped to make
that modeling explicit and readable rather than to hide it.

For a deep dive into the project, refer to the Spring Data DynamoDB documentation:

| Version                    | Reference Docs                                       | API Docs                                                                                      |
|----------------------------|------------------------------------------------------|-----------------------------------------------------------------------------------------------|
| Spring Data DynamoDB 1.1.0 | [Reference Docs](https://docs.awspring.io/spring-data-dynamodb/docs/1.1.0/reference/html/reference.html) | [API Docs](https://docs.awspring.io/spring-data-dynamodb/docs/1.1.0/apidocs/index.html) |
| Spring Data DynamoDB 1.0.0 | [Reference Docs](https://docs.awspring.io/spring-data-dynamodb/docs/1.0.0/reference/html/reference.html) | [API Docs](https://docs.awspring.io/spring-data-dynamodb/docs/1.0.0/apidocs/index.html) |

## What's New in 1.1

- **Spring Data 4.2.x baseline**: Built on Spring Data Commons 4.2.x, Spring Framework 7.1.x and Spring Boot 4.2.x
- **Spring Boot starter**: `spring-data-dynamodb-spring-boot-starter` auto-configures the mapping context, converter, template, and repositories around a `DynamoDbClient` bean
- **Table management**: `DynamoDbAdminTemplate` / `DynamoDbAdminOperations` create, delete, and describe tables derived from the entity mapping, including the secondary indexes declared by `@SecondaryIndex` views
- **Index metadata on `@SecondaryIndex`**: `type` (global or local), `projection` (`ALL`, `KEYS_ONLY`, `INCLUDE` with `nonKeyAttributes`), and per-index provisioned capacity
- **Billing on `@Table`**: `billingMode`, `readCapacityUnits` and `writeCapacityUnits` declare on-demand or provisioned capacity
- **`@KeyScalarType`**: declares the physical `S`/`N`/`B` type of a key written through a custom converter
- **Projection-aware index reads**: queries through a view whose index does not project all attributes request `ALL_PROJECTED_ATTRIBUTES`, and `consistentRead = true` is now allowed on local secondary indexes

## Features

- **Spring Boot Auto-configuration**: Starter auto-configures mapping, template, and repositories around a `DynamoDbClient` bean
- **Table Management**: Create and delete tables, with their GSIs and LSIs, from the mapping through `DynamoDbAdminOperations`
- **Spring Data Repository Support**: Familiar Spring Data repository abstractions for DynamoDB
- **Query Methods**: Derive queries from method names, or write expressions explicitly with `@Query`
- **Secondary Index Views**: Read-only, typed views over Global and Local Secondary Indexes
- **Single-Table Design**: Heterogeneous containers with `@Embedded` prefix or regex routing
- **Item-Collection Views**: Fold a partition's heterogeneous rows into one typed object via `@ItemCollectionView` and `ItemCollectionRepository`
- **Sort Key Templates**: Compose and decompose sort keys from several properties
- **Keyset Pagination**: `Window<T>` pagination backed by DynamoDB's `LastEvaluatedKey`
- **Vector Search**: Similarity search over DynamoDB vector indexes via `@VectorIndex`, `@VectorQuery` and `@VectorSearch` on a `DynamoDbRepository`
- **Optimistic Locking**: `@Version`-based conditional writes
- **PartiQL**: Execute PartiQL statements from repository methods
- **Template API**: `DynamoDbOperations` for work that does not fit a repository method
- **Event Callbacks**: Before/after save, convert, and delete events; before/after save and convert callbacks

## Compatibility with Spring Project Versions

This project has dependency and transitive dependencies on Spring Projects. The table below outlines
the versions that are compatible with Spring Data DynamoDB. Version 1.1.x is compatible with the
Spring Data 4.2.x line; use 1.0.x with Spring Data 4.1.x.

| Spring Data DynamoDB | Spring Boot | Spring Framework | Spring Data Commons | AWS Java SDK | Java |
|----------------------|-------------|------------------|---------------------|--------------|------|
| 1.1.x                | 4.2.x       | 7.1.x            | 4.2.x               | 2.x          | 17+  |
| 1.0.x                | 4.1.x       | 7.0.x            | 4.1.x               | 2.x          | 17+  |

## Getting Started

For Spring Boot, add the starter:

```xml
<dependency>
    <groupId>io.awspring.cloud</groupId>
    <artifactId>spring-data-dynamodb-spring-boot-starter</artifactId>
    <version>${spring-data-dynamodb.version}</version>
</dependency>
```

The auto-configuration registers the mapping context, converter, template, and repositories
around a `DynamoDbClient` bean. Entities and repositories are discovered from the
application package:

```java
@SpringBootApplication
public class ArenaApplication {

    public static void main(String[] args) {
        SpringApplication.run(ArenaApplication.class, args);
    }

    @Bean
    DynamoDbClient dynamoDbClient() {
        return DynamoDbClient.builder()
                .region(Region.EU_CENTRAL_1)
                .build();
    }
}
```

The starter brings AWS SDK v2. To manage the SDK version yourself, import the
`software.amazon.awssdk:bom` in your `dependencyManagement`.

The auto-configuration backs off when you provide your own `AbstractDynamoDbConfiguration`
subclass or `@EnableDynamoDbRepositories`. Each infrastructure bean (`DynamoDbTemplate`,
`DynamoDbMappingContext`, `DynamoDbConverter`, `DynamoDbConversions`,
`DynamoDbExceptionTranslator`) can be replaced by defining a bean of the same type. The
auto-configured template is a `DynamoDbAdminTemplate`, so you can also inject
`DynamoDbAdminOperations` to create or delete tables from the mapping. Set
`spring.data.dynamodb.repositories.enabled=false` to turn it off.

Without Spring Boot, or to configure the infrastructure manually, add the
`spring-data-dynamodb` dependency, extend `AbstractDynamoDbConfiguration`, and enable
repositories. The only required override is the `DynamoDbClient` bean:

```java
@Configuration
@EnableDynamoDbRepositories(basePackageClasses = TournamentRepository.class)
public class ArenaConfiguration extends AbstractDynamoDbConfiguration {

    @Bean
    @Override
    public DynamoDbClient dynamoDbClient() {
        return DynamoDbClient.builder()
                .region(Region.EU_CENTRAL_1)
                .build();
    }
}
```

Define your entity. A class-level `@Table` plus a `@PartitionKey` is the minimum:

```java
@Table(tableName = "tournament_arena")
public class Tournament {

    @PartitionKey
    private String pk;          // "TOURNAMENT#winter2026"

    @SortKey
    private String sk;          // "TOURNAMENT#winter2026"

    private String name;
    private String season;

    // getters and setters
}
```

Create a repository:

```java
public interface TournamentRepository extends DynamoDbRepository<Tournament, String> {

    List<Tournament> findByPk(String pk);

    List<Tournament> findByPkAndSkStartingWith(String pk, String prefix);
}
```

> **Note**: nothing creates tables automatically. In production, create the table and its indexes
> through your infrastructure of choice (CDK, Terraform, CloudFormation). For tests and local setup,
> `DynamoDbAdminOperations` can create them from the mapping (see [Table Management](#table-management)).

## Advanced Features

### Secondary Index Views

`@SecondaryIndex` is a **class-level** annotation that declares a read-only view over an index. The
view's `@PartitionKey`/`@SortKey` are the *index's* keys, and the module sets `IndexName` on every
read automatically — callers never pass an index name:

```java
@SecondaryIndex(name = "GSI1", tableName = "tournament_arena")
public class PlayerMatchesView {

    @PartitionKey @Column("gsi1pk") private String collectionKey;   // "PT#winter2026#p1"
    @SortKey      @Column("gsi1sk") private String itemKey;         // "MATCH#m1"

    private String region;
}
```

`tableName` is optional when every registered `@Table` entity resolves to the same physical table.
A class is either a base-table entity or an index view — never both.

Since 1.1, the view can also describe the index itself. `type` selects a global (default) or local
index, and `projection` declares which attributes the index holds:

```java
@SecondaryIndex(name = "LSI1", tableName = "tournament_arena", type = IndexType.LOCAL,
        projection = IndexProjection.INCLUDE, nonKeyAttributes = { "region" })
public class MatchesByRegionView { ... }
```

Queries through a view whose projection is not `ALL` request only the projected attributes, and
strongly consistent reads are allowed on local indexes. Table creation uses the same metadata.

### Sort Key Templates

`@SortKeyTemplate` is declared on the **class** and composes a sort key from several properties on
write, decomposing it back on read:

```java
@Table(tableName = "tournament_arena")
@SortKeyTemplate("MATCH#{matchDate}#{matchId}")
public class Match {

    @PartitionKey
    private String pk;

    private LocalDate matchDate;
    private String matchId;
}
```

The model does not need an `sk` property. The template writes the composed `sk` attribute directly and decomposes it back onto the placeholder properties when the item is read. Repository point operations use `DynamoDbCompositeId.of(partitionKey, composedSortKey)` for this model. Derived methods can compose the default base-table template from equality predicates on a leading placeholder subset; templates with an explicit `column` materialize that secondary attribute but do not auto-select an index, so query it through a typed `@SecondaryIndex` view.

### Heterogeneous Containers

`@Embedded` flattens an embedded object into the owning item, and routes each row to the one field
whose shape it actually is. Routing is decided by matching the row's sort key against `startsWith`,
`endsWith`, or `regex`:

```java
@Table(tableName = "single_table_demo")
public class CustomerRow {

    @PartitionKey @Column("PK") private String pk;   // "CUSTOMER#12345"
    @SortKey      @Column("SK") private String sk;

    @Embedded(regex = "ORDER#[^#]+")               // "ORDER#9876"
    private OrderData order;

    @Embedded(regex = "ORDER#[^#]+#LINE#[^#]+")    // "ORDER#9876#LINE#abc"
    private OrderLineData line;
}
```

Prefixes are the shorter form, but they cannot separate hierarchical sort keys where one kind's
prefix is a prefix of another's: `startsWith = "ORDER#"` matches `ORDER#9876` *and*
`ORDER#9876#LINE#abc`, so an order-line row would populate `order` as well. `regex` draws the
boundary that prefix matching cannot.

The pattern must match the **whole** sort key rather than merely appear inside it, and it is
compiled once when the entity is first mapped, so an invalid pattern fails at bootstrap. All
declared conditions must hold if you combine `regex` with `startsWith`/`endsWith`.

Ambiguity is not checked: if two members can match the same sort key, both are populated. Keep the
routes mutually exclusive.


### Item-Collection Views

`@ItemCollectionView` provides a simpler, read-only approach to modeling Single Table Design for query use cases. It groups related entities from the same partition into a single typed view, making it easier to work with heterogeneous items without manually checking each returned object.

`@ItemCollectionMember` identifies which projection row type should be mapped to each field. Routing is based on the sort key and can use `startsWith`, `endsWith`, or `regex`:

```java
@ItemCollectionView(tableName = "single_table_demo", partitionKey = "pk", sortKey = "sk")
public class CustomerRow {

    @ItemCollectionMember(regex = "ORDER#[^#]+")               // "ORDER#9876"
    private OrderData order;

    @ItemCollectionMember(regex = "ORDER#[^#]+#LINE#[^#]+")     // "ORDER#9876#LINE#abc"
    private List<OrderLineData> line;
}
```

Unlike `@Embedded`, `@ItemCollectionView` is intended specifically for read-only aggregation. It groups the matching entities into the appropriate fields of the view instead of requiring callers to inspect every returned object and check which fields are null.

The classes referenced by `@ItemCollectionMember` are projection row types and do not require `@Table`; the enclosing `@ItemCollectionView` defines the physical table and index. A projection type may still use `@Table` when it is also reused as an independently writable entity.

By default a member is routed on the view's declared `sortKey`. Set `@ItemCollectionMember(sortKey = "...")` to route it on a different attribute — useful on an index-backed view whose members are matched on distinct index sort-key attributes.

The view may also be a Java `record`. Members are supplied through the record's canonical constructor, so no setters or default constructor are required, and the projection row types may be records too:

```java
@ItemCollectionView(tableName = "single_table_demo", partitionKey = "pk", sortKey = "sk")
public record CustomerRow(
        @ItemCollectionMember(regex = "ORDER#[^#]+") OrderData order,
        @ItemCollectionMember(regex = "ORDER#[^#]+#LINE#[^#]+") List<OrderLineData> line) {
}
```

Read an item-collection view through an `ItemCollectionRepository<A>` — the read-only counterpart to
`SecondaryIndexRepository`, with a fixed set of partition-oriented finders:

```java
public interface CustomerItemCollectionRepository extends ItemCollectionRepository<CustomerRow> {
}

Optional<CustomerRow> customer = repository.findByPartitionKey("CUSTOMER#123");
```

`findByPartitionKeyAndSortKey`, `findByPartitionKeyAndSortKeyStartingWith`,
`findByPartitionKeyAndSortKeyBetween` and `existsByPartitionKey` complete the interface, and a
`@Query` method can pass a hand-written key condition straight through. Each finder folds one DynamoDB
response page and does not fetch subsequent pages implicitly. For larger collections, query the row
projection as `Window<T>`, or call `DynamoDbOperations.queryItemCollection(...)` repeatedly with the
returned `LastEvaluatedKey`.

### `@Query` — explicit expressions

When derivation cannot express a query, write the DynamoDB expression yourself. Parameters bind by
name via `@Param` (declared **without** the leading colon), and `@ExpressionName` maps a `#alias` to
a real attribute name, sidestepping DynamoDB's reserved words:

```java
public interface MatchRepository extends DynamoDbRepository<Match, String> {

    @Query(keyConditionExpression = "#pk = :pk AND #sk BETWEEN :from AND :to",
           names = { @ExpressionName(name = "#pk", value = "pk"),
                     @ExpressionName(name = "#sk", value = "sk") })
    List<Match> findInDateRange(@Param("pk") String pk,
                                @Param("from") String from,
                                @Param("to") String to);
}
```

To read a secondary index, prefer a typed `@SecondaryIndex` view (see below) queried through a
`SecondaryIndexRepository`: a base-repository `@Query(indexName = …)` still returns the base entity
type, so it only fits an index that projects everything that entity maps.

PartiQL statements bind values positionally:

```java
@Query(partiQl = "SELECT * FROM tournament_arena WHERE pk = ?")
List<ArenaItem> findByPkWithPartiQl(String pk);
```

### Pagination

DynamoDB pages by an opaque `LastEvaluatedKey`, not a numeric offset, so `Window<T>` is the supported
paginated return type. `Page<T>` and `Slice<T>` are **rejected at bootstrap**: `Page<T>` needs a total
count DynamoDB cannot provide without reading the whole table, and `Slice<T>` relies on offset-based
paging that cannot advance over a keyset cursor.

```java
Window<PlayerInTournamentView> page = repository.findWindowByCollectionKey(
        "PT#winter2026#p1", ScrollPosition.keyset(), Limit.of(25));

if (page.hasNext()) {
    ScrollPosition next = page.positionAt(page.size() - 1);
    Window<PlayerInTournamentView> more =
            repository.findWindowByCollectionKey("PT#winter2026#p1", next, Limit.of(25));
}
```

DynamoDB hands back one resume cursor per page, pointing *after* the last item, so a position is only
available for the final element — use `positionAt(window.size() - 1)`. Other indices raise
`IllegalStateException` instead of returning the page-end cursor, which would silently skip rows.

### Template API

Inject `DynamoDbOperations` (implemented by `DynamoDbTemplate`) for work that does not fit a
repository method:

```java
operations.save(match);                    // PutItem; honours @Version
operations.insert(match);                  // PutItem, fails if the key exists
operations.saveAll(List.of(m1, m2, m3));   // BatchWriteItem, chunked at 25
operations.update(match);                  // UpdateItem from the entity's current state
operations.delete(match);
```

### Table Management

`DynamoDbAdminTemplate` extends `DynamoDbTemplate` and implements `DynamoDbAdminOperations`, which
derives `CreateTable` requests from the mapping. With the Spring Boot starter the auto-configured
template is a `DynamoDbAdminTemplate`, so inject `DynamoDbAdminOperations` directly:

```java
admin.createTable(true, ArenaItem.class);     // ifNotExists: no-op when the table exists
admin.tableExists("tournament_arena");         // true
admin.getTableMetadata("tournament_arena");    // Optional<TableDescription>
admin.deleteTable(true, "tournament_arena");   // ifExists: no-op when the table is missing
```

The table key comes from the entity's `@PartitionKey`/`@SortKey` (or a `@SortKeyTemplate`), and
every `@SecondaryIndex` view mapped to the same table becomes a GSI or LSI with its declared
projection. Billing defaults to on-demand; declare provisioned capacity on `@Table`:

```java
@Table(tableName = "tournament_arena", billingMode = TableBillingMode.PROVISIONED,
        readCapacityUnits = 5, writeCapacityUnits = 5)
public class ArenaItem { ... }
```

Use the customizer overload for settings the mapping cannot express, such as streams, tags, or
vector indexes:

```java
admin.createTable(true, ArenaItem.class, request -> request
        .streamSpecification(s -> s.streamEnabled(true).streamViewType(StreamViewType.NEW_AND_OLD_IMAGES)));
```

`createTable` and `deleteTable` wait until the table is `ACTIVE` or gone, so the table is usable
when the call returns. Without the starter, build the template yourself, for example through
`AbstractDynamoDbConfiguration#dynamoDbAdminTemplate(...)` returned from an overridden
`dynamoDbTemplate` bean.

## Building from Source

This is a multi-module Maven project:

```
├── pom.xml                  # parent aggregator
├── spring-data-dynamodb/    # the library
└── docs/                    # reference documentation
```

```bash
# Build everything
./mvnw install

# Build just the library
./mvnw -pl spring-data-dynamodb -am install
```

A `Makefile` wraps the common tasks and uses [Maven Daemon](https://github.com/apache/maven-mvnd)
when it is installed, falling back to the Maven wrapper:

```bash
make build     # build and install all modules
make test      # run the full test suite
make format    # apply the Spotless code format
make check     # verify formatting without modifying sources
make docs      # build the reference guide and API docs
make clean     # remove all build output
make           # list the available targets
```

`make docs` writes the rendered reference guide to
`docs/target/generated-docs/reference/html/reference.html` and the aggregated Javadoc to
`target/site/apidocs/index.html`. The build verifies formatting without modifying source files.

Integration tests run against [Floci](https://github.com/floci-io/floci), a local AWS emulator, via
Testcontainers, so a running Docker daemon is required for the full test suite.

Code formatting is enforced by Spotless, which runs automatically during the `compile` phase. See
[SPOTLESS.md](SPOTLESS.md) for details.

## Getting in Touch

- [Discussions on Github](https://github.com/awspring/spring-data-dynamodb/discussions) - the best way to discuss anything Spring Data DynamoDB related
- [Issues on Github](https://github.com/awspring/spring-data-dynamodb/issues) - for bug reports and feature requests

Maintainer:

- Matej Nedic

## Contributing

Contributions are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md) for how to check out and build the
project, the conventions a pull request is expected to follow, and how to propose a new feature.

## Security

Please do not report security vulnerabilities through public GitHub issues. See
[SECURITY.md](SECURITY.md) for how to report them privately.

## License

This project is licensed under the Apache License 2.0 - see the [LICENSE.txt](LICENSE.txt) file for details.

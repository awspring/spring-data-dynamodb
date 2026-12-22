/*
 * Copyright 2013-2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.awspring.spring.data.dynamodb.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.awspring.spring.data.dynamodb.core.converter.MappingDynamoDbConverter;
import io.awspring.spring.data.dynamodb.core.mapping.Column;
import io.awspring.spring.data.dynamodb.core.mapping.DynamoDbMappingContext;
import io.awspring.spring.data.dynamodb.core.mapping.DynamoDbPersistentEntity;
import io.awspring.spring.data.dynamodb.core.mapping.IndexProjection;
import io.awspring.spring.data.dynamodb.core.mapping.IndexType;
import io.awspring.spring.data.dynamodb.core.mapping.ItemCollectionMember;
import io.awspring.spring.data.dynamodb.core.mapping.ItemCollectionView;
import io.awspring.spring.data.dynamodb.core.mapping.PartitionKey;
import io.awspring.spring.data.dynamodb.core.mapping.SecondaryIndex;
import io.awspring.spring.data.dynamodb.core.mapping.SortKey;
import io.awspring.spring.data.dynamodb.core.mapping.Table;
import io.awspring.spring.data.dynamodb.request.DynamoDbQueryRequest;
import io.awspring.spring.data.dynamodb.request.DynamoDbScanRequest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.Select;

@DisplayName("StatementFactory -- builds AWS SDK request objects from entities")
class StatementFactoryTest {

	private DynamoDbMappingContext mappingContext;
	private StatementFactory statementFactory;

	@BeforeEach
	void setUp() {
		this.mappingContext = new DynamoDbMappingContext();
		MappingDynamoDbConverter converter = new MappingDynamoDbConverter(mappingContext);
		converter.afterPropertiesSet();
		this.statementFactory = new StatementFactory(converter);
	}

	@Test
	void existsByKeyBuildsProjectionOnlyGetItemForPartitionKeyOnly() {
		DynamoDbPersistentEntity<?> entity = mappingContext.getRequiredPersistentEntity(Match.class);

		GetItemRequest request = statementFactory.existsByKey("cust-1", null, "orders", entity);

		assertEquals("#__pk", request.projectionExpression());
		assertTrue(request.expressionAttributeNames().containsKey("#__pk"));
		assertEquals("tournamentId", request.expressionAttributeNames().get("#__pk"));
		assertFalse(request.consistentRead());
		assertTrue(request.key().containsKey("tournamentId"));
		assertFalse(request.key().containsKey("matchId"));
	}

	@Test
	void existsByKeyIncludesSortKeyWhenProvided() {
		DynamoDbPersistentEntity<?> entity = mappingContext.getRequiredPersistentEntity(Match.class);

		GetItemRequest request = statementFactory.existsByKey("cust-1", "match-1", "orders", entity);

		assertEquals("#__pk", request.projectionExpression());
		assertTrue(request.key().containsKey("tournamentId"));
		assertTrue(request.key().containsKey("matchId"));
	}

	@Test
	@DisplayName("strongly consistent GSI queries are rejected before reaching the SDK")
	void stronglyConsistentGsiQueriesAreRejectedBeforeReachingTheSdk() {
		DynamoDbPersistentEntity<?> entity = mappingContext.getRequiredPersistentEntity(GlobalRoundView.class);
		DynamoDbQueryRequest request = DynamoDbQueryRequest.Builder.request().withIndexName("gsi1")
				.withConsistentRead(Boolean.TRUE).build();

		InvalidDataAccessApiUsageException ex = assertThrows(InvalidDataAccessApiUsageException.class,
				() -> statementFactory.query("orders", entity, request, null));

		assertTrue(ex.getMessage().contains("eventually consistent"));
	}

	@Test
	@DisplayName("strongly consistent GSI scans are rejected before reaching the SDK")
	void stronglyConsistentGsiScansAreRejectedBeforeReachingTheSdk() {
		DynamoDbPersistentEntity<?> entity = mappingContext.getRequiredPersistentEntity(GlobalRoundView.class);
		DynamoDbScanRequest request = DynamoDbScanRequest.Builder.builder().withIndexName("gsi1")
				.withConsistentRead(true).build();

		InvalidDataAccessApiUsageException ex = assertThrows(InvalidDataAccessApiUsageException.class,
				() -> statementFactory.scan("orders", request, entity));

		assertTrue(ex.getMessage().contains("eventually consistent"));
	}

	@Test
	@DisplayName("strongly consistent LSI queries and scans are allowed for every mapped reader")
	void stronglyConsistentLsiReadsAreAllowed() {
		DynamoDbPersistentEntity<?> view = mappingContext.getRequiredPersistentEntity(LocalRoundView.class);
		DynamoDbPersistentEntity<?> base = mappingContext.getRequiredPersistentEntity(Match.class);
		DynamoDbPersistentEntity<?> collection = mappingContext.getRequiredPersistentEntity(LocalRoundCollection.class);
		DynamoDbQueryRequest query = DynamoDbQueryRequest.request().withIndexName("local_round")
				.withConsistentRead(Boolean.TRUE).build();
		DynamoDbScanRequest scan = DynamoDbScanRequest.Builder.builder().withIndexName("local_round")
				.withConsistentRead(true).build();

		assertTrue(statementFactory.query("orders", view, query, null).consistentRead());
		assertTrue(statementFactory.query("orders", base, query, null).consistentRead());
		assertTrue(statementFactory.query("orders", collection,
				DynamoDbQueryRequest.request().withConsistentRead(Boolean.TRUE).build(), null, "local_round")
				.consistentRead());
		assertTrue(statementFactory.scan("orders", scan, view).consistentRead());
		assertTrue(statementFactory.scan("orders", scan, base).consistentRead());
	}

	@Test
	@DisplayName("an unmapped named index is left to DynamoDB to validate")
	void unknownIndexConsistencyIsLeftToDynamoDb() {
		DynamoDbPersistentEntity<?> entity = mappingContext.getRequiredPersistentEntity(Match.class);
		DynamoDbQueryRequest query = DynamoDbQueryRequest.request().withIndexName("unmapped")
				.withConsistentRead(Boolean.TRUE).build();

		assertTrue(statementFactory.query("orders", entity, query, null).consistentRead());
	}

	@Test
	@DisplayName("queries request ALL_ATTRIBUTES on the base table and on indexes projected with ALL")
	void queriesSelectAllAttributesWithoutNarrowProjection() {
		mappingContext.getRequiredPersistentEntity(KeysOnlyRoundView.class);
		DynamoDbPersistentEntity<?> entity = mappingContext.getRequiredPersistentEntity(Match.class);

		assertEquals(Select.ALL_ATTRIBUTES,
				statementFactory.query("orders", entity, DynamoDbQueryRequest.request().build(), null).select());
		assertEquals(Select.ALL_ATTRIBUTES, statementFactory
				.query("orders", entity, DynamoDbQueryRequest.request().withIndexName("gsi1").build(), null).select());
	}

	@Test
	@DisplayName("queries through a view of a KEYS_ONLY index request ALL_PROJECTED_ATTRIBUTES")
	void viewOfNarrowIndexSelectsProjectedAttributes() {
		DynamoDbPersistentEntity<?> view = mappingContext.getRequiredPersistentEntity(KeysOnlyRoundView.class);

		QueryRequest request = statementFactory.query("orders", view,
				DynamoDbQueryRequest.request().withIndexName("by_round").build(), null);

		assertEquals(Select.ALL_PROJECTED_ATTRIBUTES, request.select());
	}

	@Test
	@DisplayName("every reader of a narrow index requests ALL_PROJECTED_ATTRIBUTES, not only the declaring view")
	void otherReadersOfNarrowIndexSelectProjectedAttributes() {
		mappingContext.getRequiredPersistentEntity(KeysOnlyRoundView.class);
		DynamoDbPersistentEntity<?> baseEntity = mappingContext.getRequiredPersistentEntity(Match.class);
		DynamoDbPersistentEntity<?> collection = mappingContext.getRequiredPersistentEntity(RoundCollection.class);

		assertEquals(Select.ALL_PROJECTED_ATTRIBUTES, statementFactory
				.query("orders", baseEntity, DynamoDbQueryRequest.request().withIndexName("by_round").build(), null)
				.select());
		assertEquals(Select.ALL_PROJECTED_ATTRIBUTES, statementFactory
				.query("orders", collection, DynamoDbQueryRequest.request().build(), null, "by_round").select());
	}

	@Test
	@DisplayName("a narrow projection on another table's index of the same name does not apply")
	void narrowIndexOnOtherTableDoesNotApply() {
		mappingContext.getRequiredPersistentEntity(KeysOnlyRoundView.class);
		DynamoDbPersistentEntity<?> entity = mappingContext.getRequiredPersistentEntity(Match.class);

		assertEquals(Select.ALL_ATTRIBUTES, statementFactory
				.query("archive", entity, DynamoDbQueryRequest.request().withIndexName("by_round").build(), null)
				.select());
	}

	@Table(tableName = "orders")
	static class Match {
		@PartitionKey
		String tournamentId;
		@SortKey
		String matchId;
		String round;
	}

	@SecondaryIndex(name = "gsi1", tableName = "orders")
	static class GlobalRoundView {
		@PartitionKey
		@Column("round")
		String round;
	}

	@SecondaryIndex(name = "local_round", tableName = "orders", type = IndexType.LOCAL)
	static class LocalRoundView {
		@PartitionKey
		@Column("tournamentId")
		String tournamentId;
		@SortKey
		@Column("round")
		String round;
	}

	@ItemCollectionView(tableName = "orders", indexName = "local_round", partitionKey = "tournamentId", sortKey = "round")
	static class LocalRoundCollection {
		@ItemCollectionMember(startsWith = "ROUND#")
		List<MatchRow> matches;
	}

	@SecondaryIndex(name = "by_round", tableName = "orders", projection = IndexProjection.KEYS_ONLY)
	static class KeysOnlyRoundView {
		@PartitionKey
		@Column("round")
		String round;
	}

	@ItemCollectionView(tableName = "orders", indexName = "by_round", partitionKey = "round", sortKey = "matchId")
	static class RoundCollection {
		@ItemCollectionMember(startsWith = "MATCH#")
		List<MatchRow> matches;
	}

	static class MatchRow {
		@PartitionKey
		@Column("round")
		String round;
		@SortKey
		@Column("matchId")
		String matchId;
	}
}

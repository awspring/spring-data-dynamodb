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
package io.awspring.spring.data.dynamodb.core.mapping;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.data.mapping.MappingException;
import org.springframework.util.StringUtils;

/**
 * @author Matej Nedic
 * @since 1.0.0
 */
public class BasicDynamoDbPersistentEntityMetadataVerifier implements DynamoDbPersistentEntityMetadataVerifier {

	@Override
	public void verify(DynamoDbPersistentEntity<?> entity) throws MappingException {
		if (entity.getType().isInterface()) {
			return;
		}

		boolean hasTable = entity.isAnnotationPresent(Table.class);
		boolean isView = entity.isSecondaryIndexView();
		boolean itemCollectionView = entity.isItemCollectionView();

		int categories = (hasTable ? 1 : 0) + (isView ? 1 : 0) + (itemCollectionView ? 1 : 0);
		if (categories > 1) {
			throw new VerifierMappingExceptions(entity, List.of(new MappingException(String.format(
					"%s declares more than one of @Table, @SecondaryIndex and @ItemCollectionView; a class must be "
							+ "exactly one of: a base-table entity, a read-only secondary-index view, or a "
							+ "read-only item-collection view",
					entity.getType().getName()))));
		}

		if (itemCollectionView) {
			verifyItemCollectionView(entity);
			return;
		}

		if (isView) {
			verifyView(entity);
			return;
		}

		if (!hasTable) {
			return;
		}

		List<MappingException> exceptions = new ArrayList<>();

		if (entity.getIdProperty() == null) {
			exceptions.add(new MappingException(String
					.format("%s must declare exactly one @Id / @PartitionKey property", entity.getType().getName())));
		}

		IndexKeySchema baseTableSchema = entity.getKeySchema();
		if (baseTableSchema.sortKeys().size() > 1) {
			exceptions.add(new MappingException(String.format("%s base table must have at most one sort key; found %d",
					entity.getType().getName(), baseTableSchema.sortKeys().size())));
		}

		verifyDerivedProperties(entity, exceptions);
		verifyTableBilling(entity, exceptions);

		if (!exceptions.isEmpty()) {
			fail(entity, exceptions);
		}
	}

	private static void verifyTableBilling(DynamoDbPersistentEntity<?> entity, List<MappingException> exceptions) {
		Table table = entity.findAnnotation(Table.class);
		if (table == null) {
			return;
		}
		long read = table.readCapacityUnits();
		long write = table.writeCapacityUnits();
		if (table.billingMode() == TableBillingMode.PROVISIONED && (read < 1 || write < 1)) {
			exceptions.add(new MappingException(String.format(
					"%s @Table uses billingMode PROVISIONED and must declare readCapacityUnits and writeCapacityUnits "
							+ "of at least 1; found %d and %d",
					entity.getType().getName(), read, write)));
		}
		if (table.billingMode() != TableBillingMode.PROVISIONED && (read != 0 || write != 0)) {
			exceptions.add(new MappingException(String.format(
					"%s @Table declares readCapacityUnits/writeCapacityUnits (%d/%d) but billingMode %s; capacity "
							+ "units are only allowed with billingMode PROVISIONED",
					entity.getType().getName(), read, write, table.billingMode())));
		}
	}

	private static void verifyIndexCapacity(DynamoDbPersistentEntity<?> entity, List<MappingException> exceptions) {
		SecondaryIndex index = entity.findAnnotation(SecondaryIndex.class);
		if (index == null) {
			return;
		}
		long read = index.readCapacityUnits();
		long write = index.writeCapacityUnits();
		if (read == 0 && write == 0) {
			return;
		}
		if (index.type() == IndexType.LOCAL) {
			exceptions.add(new MappingException(String.format(
					"%s is a LOCAL @SecondaryIndex view and must not declare readCapacityUnits/writeCapacityUnits; a "
							+ "local secondary index uses the table's capacity",
					entity.getType().getName())));
		}
		else if (read < 1 || write < 1) {
			exceptions.add(new MappingException(String.format(
					"%s @SecondaryIndex view must declare both readCapacityUnits and writeCapacityUnits of at least 1, "
							+ "or neither to use the table's capacity; found %d and %d",
					entity.getType().getName(), read, write)));
		}
	}

	private static void verifyDerivedProperties(DynamoDbPersistentEntity<?> entity, List<MappingException> exceptions) {

		Set<String> placeholders = new LinkedHashSet<>();
		for (SortKeyTemplate annotation : AnnotatedElementUtils.findMergedRepeatableAnnotations(entity.getType(),
				SortKeyTemplate.class, SortKeyTemplate.List.class)) {
			placeholders.addAll(KeyTemplate.parse(annotation.value()).placeholderNames());
		}

		for (DynamoDbPersistentProperty property : entity) {
			if (!property.isDerived()) {
				continue;
			}
			if (!property.getKeyRoles().isEmpty()) {
				exceptions.add(new MappingException(String.format(
						"%s.%s is annotated @Derived but is a key property; a key attribute must always be written",
						entity.getType().getName(), property.getName())));
				continue;
			}
			if (property.getType().isPrimitive()) {
				exceptions.add(new MappingException(String.format(
						"%s.%s is annotated @Derived but has primitive type %s; use the boxed type so the value can be "
								+ "left unset before it is decomposed on read",
						entity.getType().getName(), property.getName(), property.getType().getName())));
				continue;
			}
			if (!placeholders.contains(property.getName())) {
				exceptions.add(new MappingException(String.format(
						"%s.%s is annotated @Derived but is not a @SortKeyTemplate placeholder, so its value could not "
								+ "be recovered on read; declared placeholders: %s",
						entity.getType().getName(), property.getName(), placeholders)));
			}
		}
	}

	private static void verifyItemCollectionView(DynamoDbPersistentEntity<?> entity) {
		List<MappingException> exceptions = new ArrayList<>();

		ItemCollectionView annotation = entity.findAnnotation(ItemCollectionView.class);
		if (annotation == null) {
			return;
		}

		if (!StringUtils.hasText(annotation.tableName())) {
			exceptions.add(new MappingException(
					String.format("%s @ItemCollectionView.tableName() must not be blank", entity.getType().getName())));
		}
		if (!StringUtils.hasText(annotation.partitionKey())) {
			exceptions.add(new MappingException(String.format("%s @ItemCollectionView.partitionKey() must not be blank",
					entity.getType().getName())));
		}

		boolean gsiScoped = StringUtils.hasText(annotation.indexName());
		boolean viewSortKeyBlank = !StringUtils.hasText(annotation.sortKey());
		if (viewSortKeyBlank && !gsiScoped) {
			exceptions.add(new MappingException(String.format(
					"%s @ItemCollectionView.sortKey() must not be blank for a base-table item-collection view; DynamoDB only lets "
							+ "multiple items share a partition key via a composite (partition key + sort key) primary "
							+ "key, so a base-table item-collection view requires a sort-key attribute",
					entity.getType().getName())));
		}

		int childrenCount = 0;
		for (DynamoDbPersistentProperty property : entity) {
			if (!property.isItemCollectionMember()) {
				continue;
			}
			childrenCount++;

			if (viewSortKeyBlank && gsiScoped) {
				ItemCollectionMember memberRule = property.getItemCollectionMember();
				if (memberRule == null || !StringUtils.hasText(memberRule.sortKey())) {
					exceptions.add(new MappingException(String.format(
							"%s.%s must declare its own @ItemCollectionMember.sortKey(); when a GSI-scoped @ItemCollectionView "
									+ "leaves sortKey() blank, every @ItemCollectionMember must name the column it reads its "
									+ "routing value from",
							entity.getType().getName(), property.getName())));
				}
			}

			Class<?> rowType = property.isCollectionLike() ? (property.getTypeInformation().getComponentType() != null
					? property.getTypeInformation().getComponentType().getType()
					: null) : property.getType();

			if (rowType == null) {
				exceptions.add(new MappingException(String.format(
						"%s.%s is annotated @ItemCollectionMember but its List has no resolvable element type",
						entity.getType().getName(), property.getName())));
				continue;
			}

			ItemCollectionMember rule = property.getItemCollectionMember();
			boolean routed = rule != null && (StringUtils.hasText(rule.regex())
					|| StringUtils.hasText(rule.startsWith()) || StringUtils.hasText(rule.endsWith()));
			if (!routed) {
				exceptions.add(new MappingException(String.format(
						"%s.%s is annotated @ItemCollectionMember but declares none of startsWith/endsWith/regex; an "
								+ "item-collection member must declare a routing pattern",
						entity.getType().getName(), property.getName())));
			}
		}

		if (childrenCount == 0) {
			exceptions.add(new MappingException(String.format(
					"%s is an @ItemCollectionView and must declare at least one @ItemCollectionMember member",
					entity.getType().getName())));
		}

		if (!exceptions.isEmpty()) {
			fail(entity, exceptions);
		}
	}

	private static void verifyView(DynamoDbPersistentEntity<?> entity) {
		List<MappingException> exceptions = new ArrayList<>();

		List<Integer> partitionOrders = new ArrayList<>();
		List<Integer> sortOrders = new ArrayList<>();
		for (DynamoDbPersistentProperty property : entity) {
			for (KeyRole role : property.getKeyRoles()) {
				if (role.keyType() == KeyRole.KeyType.PARTITION) {
					partitionOrders.add(role.order());
				}
				else {
					sortOrders.add(role.order());
				}
			}
		}

		if (partitionOrders.isEmpty()) {
			exceptions.add(new MappingException(
					String.format("%s is a @SecondaryIndex view and must declare 1-4 @PartitionKey attributes; found 0",
							entity.getType().getName())));
		}
		else if (partitionOrders.size() > 4) {
			exceptions.add(new MappingException(
					String.format("%s @SecondaryIndex view may declare at most 4 @PartitionKey attributes; found %d",
							entity.getType().getName(), partitionOrders.size())));
		}
		else {
			checkContiguous(entity, "partition key", partitionOrders, exceptions);
		}

		if (sortOrders.size() > 4) {
			exceptions.add(new MappingException(
					String.format("%s @SecondaryIndex view may declare at most 4 @SortKey attributes; found %d",
							entity.getType().getName(), sortOrders.size())));
		}
		else if (!sortOrders.isEmpty()) {
			checkContiguous(entity, "sort key", sortOrders, exceptions);
		}

		if (!AnnotatedElementUtils
				.findMergedRepeatableAnnotations(entity.getType(), SortKeyTemplate.class, SortKeyTemplate.List.class)
				.isEmpty()) {
			exceptions.add(new MappingException(String
					.format("%s is a @SecondaryIndex view and must not declare @SortKeyTemplate; a template composes a "
							+ "written attribute and views are read-only", entity.getType().getName())));
		}

		if (entity.getIndexType() == IndexType.LOCAL && (partitionOrders.size() != 1 || sortOrders.size() != 1)) {
			exceptions.add(new MappingException(String.format(
					"%s is a LOCAL @SecondaryIndex view and must declare exactly one @PartitionKey (the base table "
							+ "partition key) and exactly one @SortKey; found %d partition and %d sort key attributes",
					entity.getType().getName(), partitionOrders.size(), sortOrders.size())));
		}

		verifyProjection(entity, exceptions);
		verifyIndexCapacity(entity, exceptions);

		if (!exceptions.isEmpty()) {
			fail(entity, exceptions);
		}
	}

	private static void verifyProjection(DynamoDbPersistentEntity<?> entity, List<MappingException> exceptions) {
		IndexProjection projection = entity.getIndexProjection();
		List<String> nonKeyAttributes = entity.getIndexNonKeyAttributes();

		if (projection == IndexProjection.INCLUDE && nonKeyAttributes.isEmpty()) {
			exceptions.add(new MappingException(String.format(
					"%s @SecondaryIndex view uses projection INCLUDE and must list at least one nonKeyAttributes entry",
					entity.getType().getName())));
		}
		if (projection != IndexProjection.INCLUDE && !nonKeyAttributes.isEmpty()) {
			exceptions.add(new MappingException(String.format(
					"%s @SecondaryIndex view declares nonKeyAttributes %s but uses projection %s; nonKeyAttributes "
							+ "are only allowed with projection INCLUDE",
					entity.getType().getName(), nonKeyAttributes, projection)));
		}

		Set<String> seen = new LinkedHashSet<>();
		for (String attribute : nonKeyAttributes) {
			if (!StringUtils.hasText(attribute)) {
				exceptions.add(new MappingException(
						String.format("%s @SecondaryIndex view declares a blank nonKeyAttributes entry",
								entity.getType().getName())));
			}
			else if (!seen.add(attribute)) {
				exceptions.add(new MappingException(
						String.format("%s @SecondaryIndex view declares nonKeyAttributes entry '%s' more than once",
								entity.getType().getName(), attribute)));
			}
		}
	}

	private static void checkContiguous(DynamoDbPersistentEntity<?> entity, String label, List<Integer> orders,
			List<MappingException> exceptions) {
		List<Integer> sorted = new ArrayList<>(orders);
		Collections.sort(sorted);
		for (int i = 0; i < sorted.size(); i++) {
			if (sorted.get(i) != i) {
				exceptions.add(new MappingException(String.format(
						"%s @SecondaryIndex view %s attributes must use contiguous order() starting at 0 with no "
								+ "gaps or duplicates; found orders %s",
						entity.getType().getName(), label, orders)));
				return;
			}
		}
	}

	private static void fail(DynamoDbPersistentEntity<?> entity, List<MappingException> exceptions) {
		throw new VerifierMappingExceptions(entity, exceptions);
	}
}

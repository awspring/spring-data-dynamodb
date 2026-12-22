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

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.core.annotation.AliasFor;
import org.springframework.data.annotation.Persistent;

/**
 * Maps a read-only entity view to a DynamoDB secondary index.
 *
 * @author Matej Nedic
 * @since 1.0.0
 */
@Documented
@Persistent
@Inherited
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface SecondaryIndex {

	/**
	 * @return the index name
	 */
	@AliasFor("name")
	String value() default "";

	/**
	 * @return the index name
	 */
	@AliasFor("value")
	String name() default "";

	/**
	 * @return the physical table name, or empty to resolve it from mapped table entities
	 */
	String tableName() default "";

	/**
	 * Declares whether the index is global or local. Table creation through {@code DynamoDbAdminTemplate} uses it to
	 * create the index as a GSI or an LSI.
	 * @return the index type
	 * @since 1.1.0
	 */
	IndexType type() default IndexType.GLOBAL;

	/**
	 * Declares which attributes the index projects. Table creation through {@code DynamoDbAdminTemplate} creates the
	 * index with this projection, and queries through the view request only projected attributes when it is not
	 * {@link IndexProjection#ALL}.
	 * @return the index projection
	 * @since 1.1.0
	 */
	IndexProjection projection() default IndexProjection.ALL;

	/**
	 * Names the non-key attributes projected into the index. Required with {@link IndexProjection#INCLUDE} and not
	 * allowed with any other projection.
	 * @return the physical names of the projected non-key attributes
	 * @since 1.1.0
	 */
	String[] nonKeyAttributes() default {};

	/**
	 * Provisioned read capacity units of a {@link IndexType#GLOBAL} index on a {@link TableBillingMode#PROVISIONED}
	 * table. {@code 0} uses the table's capacity. Not allowed on a {@link IndexType#LOCAL} index, which shares the
	 * table's capacity, or on an on-demand table.
	 * @return the read capacity units, or {@code 0} for the table's
	 * @since 1.1.0
	 */
	long readCapacityUnits() default 0;

	/**
	 * Provisioned write capacity units of a {@link IndexType#GLOBAL} index on a {@link TableBillingMode#PROVISIONED}
	 * table. {@code 0} uses the table's capacity. Not allowed on a {@link IndexType#LOCAL} index, which shares the
	 * table's capacity, or on an on-demand table.
	 * @return the write capacity units, or {@code 0} for the table's
	 * @since 1.1.0
	 */
	long writeCapacityUnits() default 0;
}

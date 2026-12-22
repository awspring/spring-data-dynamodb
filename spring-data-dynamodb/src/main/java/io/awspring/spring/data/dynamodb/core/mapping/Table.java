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

import java.lang.annotation.*;
import org.springframework.core.annotation.AliasFor;
import org.springframework.data.annotation.Persistent;

/**
 * Maps an entity to a DynamoDB table.
 *
 * @author Matej Nedic
 * @since 1.0.0
 */
@Documented
@Persistent
@Inherited
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.TYPE })
public @interface Table {

	/**
	 * @return the physical table name
	 */
	@AliasFor("tableName")
	String value() default "";

	/**
	 * @return the physical table name
	 */
	@AliasFor("value")
	String tableName() default "";

	/**
	 * Declares the table's capacity mode. Table creation through {@code DynamoDbAdminTemplate} uses it. The default,
	 * {@link TableBillingMode#UNSET}, declares nothing. When several {@code @Table} entities share one physical table,
	 * those that declare a mode must declare the same mode and capacity; when none does, the table is on-demand.
	 * @return the billing mode, or {@link TableBillingMode#UNSET}
	 * @since 1.1.0
	 */
	TableBillingMode billingMode() default TableBillingMode.UNSET;

	/**
	 * @return the provisioned read capacity units; required with {@link TableBillingMode#PROVISIONED} and not allowed
	 * otherwise
	 * @since 1.1.0
	 */
	long readCapacityUnits() default 0;

	/**
	 * @return the provisioned write capacity units; required with {@link TableBillingMode#PROVISIONED} and not allowed
	 * otherwise
	 * @since 1.1.0
	 */
	long writeCapacityUnits() default 0;

}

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
package io.awspring.spring.data.dynamodb.boot.autoconfigure;

import io.awspring.spring.data.dynamodb.config.AbstractDynamoDbConfiguration;
import io.awspring.spring.data.dynamodb.core.DynamoDbAdminOperations;
import io.awspring.spring.data.dynamodb.core.DynamoDbAdminTemplate;
import io.awspring.spring.data.dynamodb.core.DynamoDbExceptionTranslator;
import io.awspring.spring.data.dynamodb.core.DynamoDbOperations;
import io.awspring.spring.data.dynamodb.core.DynamoDbTemplate;
import io.awspring.spring.data.dynamodb.core.converter.DynamoDbConversions;
import io.awspring.spring.data.dynamodb.core.converter.DynamoDbConverter;
import io.awspring.spring.data.dynamodb.core.mapping.DynamoDbMappingContext;
import io.awspring.spring.data.dynamodb.core.mapping.ItemCollectionView;
import io.awspring.spring.data.dynamodb.core.mapping.SecondaryIndex;
import io.awspring.spring.data.dynamodb.core.mapping.Table;
import io.awspring.spring.data.dynamodb.repository.config.DynamoDbRepositoryConfigurationExtension;
import io.awspring.spring.data.dynamodb.repository.config.EnableDynamoDbRepositories;
import java.util.Set;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.persistence.autoconfigure.EntityScanner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.convert.PropertyValueConversions;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

/**
 * {@link EnableAutoConfiguration Auto-configuration} for Spring Data's DynamoDB Repositories.
 * <p>
 * Once in effect, the auto-configuration is the equivalent of enabling DynamoDB repositories using the
 * {@link EnableDynamoDbRepositories @EnableDynamoDbRepositories} annotation and providing an
 * {@link AbstractDynamoDbConfiguration} subclass.
 *
 * @author Matej Nedic
 * @since 1.1.0
 * @see EnableDynamoDbRepositories
 */
@AutoConfiguration
@ConditionalOnBean(DynamoDbClient.class)
@ConditionalOnClass({ DynamoDbClient.class, AbstractDynamoDbConfiguration.class })
@ConditionalOnBooleanProperty(name = "spring.data.dynamodb.repositories.enabled", matchIfMissing = true)
public final class DynamoDbRepositoriesAutoConfiguration {

	@Configuration(proxyBeanMethods = false)
	@ConditionalOnMissingBean(DynamoDbRepositoryConfigurationExtension.class)
	@Import(DynamoDbRepositoriesRegistrar.class)
	static class DynamoDbRepositoriesConfiguration {

	}

	@Configuration(proxyBeanMethods = false)
	@ConditionalOnMissingBean(AbstractDynamoDbConfiguration.class)
	static class SpringBootDynamoDbConfiguration extends AbstractDynamoDbConfiguration {

		private final ApplicationContext applicationContext;

		SpringBootDynamoDbConfiguration(ApplicationContext applicationContext) {
			this.applicationContext = applicationContext;
		}

		@Override
		protected Set<Class<?>> getInitialEntitySet() throws ClassNotFoundException {
			return new EntityScanner(this.applicationContext).scan(Table.class, SecondaryIndex.class,
					ItemCollectionView.class);
		}

		@Override
		@Bean
		@ConditionalOnMissingBean
		public DynamoDbMappingContext dynamoDbMappingContext(DynamoDbConversions dynamoDbConversions)
				throws ClassNotFoundException {
			return super.dynamoDbMappingContext(dynamoDbConversions);
		}

		@Override
		@Bean
		@ConditionalOnMissingBean
		public DynamoDbConverter dynamoDbConverter(DynamoDbMappingContext dynamoDbMappingContext,
				DynamoDbConversions dynamoDbConversions, PropertyValueConversions propertyValueConversions) {
			return super.dynamoDbConverter(dynamoDbMappingContext, dynamoDbConversions, propertyValueConversions);
		}

		@Override
		@Bean
		@ConditionalOnMissingBean
		public DynamoDbConversions customConversions() {
			return super.customConversions();
		}

		@Override
		@Bean
		@ConditionalOnMissingBean
		public PropertyValueConversions propertyValueConversions() {
			return super.propertyValueConversions();
		}

		@Override
		@Bean
		@ConditionalOnMissingBean
		public DynamoDbExceptionTranslator dynamoDbExceptionTranslator() {
			return super.dynamoDbExceptionTranslator();
		}

		/**
		 * Registers the template as a {@link DynamoDbAdminTemplate}, so the single {@code dynamoDbTemplate} bean serves
		 * both {@link DynamoDbTemplate} and {@link DynamoDbAdminOperations} injection points.
		 */
		@Override
		@Bean
		@ConditionalOnMissingBean(DynamoDbOperations.class)
		public DynamoDbAdminTemplate dynamoDbTemplate(DynamoDbClient dynamoDbClient,
				DynamoDbConverter dynamoDbConverter, DynamoDbExceptionTranslator dynamoDbExceptionTranslator) {
			return super.dynamoDbAdminTemplate(dynamoDbClient, dynamoDbConverter, dynamoDbExceptionTranslator);
		}

	}

}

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.awspring.spring.data.dynamodb.boot.autoconfigure.domain.TestEntity;
import io.awspring.spring.data.dynamodb.boot.autoconfigure.domain.TestEntityRepository;
import io.awspring.spring.data.dynamodb.config.AbstractDynamoDbConfiguration;
import io.awspring.spring.data.dynamodb.core.DynamoDbAdminOperations;
import io.awspring.spring.data.dynamodb.core.DynamoDbAdminTemplate;
import io.awspring.spring.data.dynamodb.core.DynamoDbExceptionTranslator;
import io.awspring.spring.data.dynamodb.core.DynamoDbOperations;
import io.awspring.spring.data.dynamodb.core.DynamoDbTemplate;
import io.awspring.spring.data.dynamodb.core.converter.DynamoDbConversions;
import io.awspring.spring.data.dynamodb.core.converter.DynamoDbConverter;
import io.awspring.spring.data.dynamodb.core.mapping.DynamoDbMappingContext;
import io.awspring.spring.data.dynamodb.repository.config.EnableDynamoDbRepositories;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

/**
 * Tests for {@link DynamoDbRepositoriesAutoConfiguration}.
 *
 * @author Matej Nedic
 * @since 1.1.0
 */
class DynamoDbRepositoriesAutoConfigurationTests {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(DynamoDbRepositoriesAutoConfiguration.class));

	@Test
	void backsOffWithNoDynamoDbClient() {
		this.contextRunner.withUserConfiguration(TestConfiguration.class).run((context) -> {
			assertThat(context).hasNotFailed();
			assertThat(context).doesNotHaveBean(DynamoDbTemplate.class);
			assertThat(context).doesNotHaveBean(TestEntityRepository.class);
		});
	}

	@Test
	void registersInfrastructureAndRepositories() {
		this.contextRunner.withUserConfiguration(TestConfiguration.class, ClientConfiguration.class).run((context) -> {
			assertThat(context).hasSingleBean(DynamoDbMappingContext.class);
			assertThat(context).hasSingleBean(DynamoDbConversions.class);
			assertThat(context).hasSingleBean(DynamoDbConverter.class);
			assertThat(context).hasSingleBean(DynamoDbExceptionTranslator.class);
			assertThat(context).hasSingleBean(DynamoDbTemplate.class);
			assertThat(context).hasSingleBean(TestEntityRepository.class);
		});
	}

	@Test
	void registersTemplateAsAdminTemplate() {
		this.contextRunner.withUserConfiguration(TestConfiguration.class, ClientConfiguration.class).run((context) -> {
			assertThat(context).hasSingleBean(DynamoDbTemplate.class);
			assertThat(context).hasSingleBean(DynamoDbOperations.class);
			assertThat(context).hasSingleBean(DynamoDbAdminOperations.class);
			assertThat(context).getBean("dynamoDbTemplate").isInstanceOf(DynamoDbAdminTemplate.class);
			assertThat(context.getBean(DynamoDbAdminTemplate.class).getExceptionTranslator())
					.isSameAs(context.getBean(DynamoDbExceptionTranslator.class));
		});
	}

	@Test
	void backsOffAdminTemplateWhenUserDefinesTemplate() {
		this.contextRunner.withUserConfiguration(TestConfiguration.class, ClientConfiguration.class,
				UserTemplateConfiguration.class).run((context) -> {
					assertThat(context).hasSingleBean(DynamoDbTemplate.class);
					assertThat(context).getBean("dynamoDbTemplate").isNotInstanceOf(DynamoDbAdminTemplate.class);
					assertThat(context).doesNotHaveBean(DynamoDbAdminOperations.class);
				});
	}

	@Test
	void entityScanDeterminesInitialEntitySet() {
		this.contextRunner
				.withUserConfiguration(TestConfiguration.class, EntityScanConfiguration.class,
						ClientConfiguration.class)
				.run((context) -> assertThat(context.getBean(DynamoDbMappingContext.class).getPersistentEntities())
						.extracting((entity) -> (Object) entity.getType()).contains(TestEntity.class));
	}

	@Test
	void doesNotRegisterRepositoriesWhenDisabled() {
		this.contextRunner.withUserConfiguration(TestConfiguration.class, ClientConfiguration.class)
				.withPropertyValues("spring.data.dynamodb.repositories.enabled=false").run((context) -> {
					assertThat(context).doesNotHaveBean(DynamoDbTemplate.class);
					assertThat(context).doesNotHaveBean(TestEntityRepository.class);
				});
	}

	@Test
	void honoursUsersEnableDynamoDbRepositoriesConfiguration() {
		this.contextRunner.withUserConfiguration(EnableRepositoriesConfiguration.class, ClientConfiguration.class)
				.run((context) -> {
					assertThat(context).hasSingleBean(TestEntityRepository.class);
					assertThat(context).hasSingleBean(DynamoDbTemplate.class);
				});
	}

	@Test
	void backsOffWhenUserProvidesAbstractDynamoDbConfiguration() {
		this.contextRunner.withUserConfiguration(TestConfiguration.class, UserDynamoDbConfiguration.class)
				.run((context) -> {
					assertThat(context).hasSingleBean(AbstractDynamoDbConfiguration.class);
					assertThat(context).hasSingleBean(UserDynamoDbConfiguration.class);
					assertThat(context).hasSingleBean(DynamoDbTemplate.class);
					assertThat(context).hasSingleBean(TestEntityRepository.class);
				});
	}

	@Test
	void allowsUserToDefineCustomConversions() {
		DynamoDbConversions conversions = new DynamoDbConversions(List.of());
		this.contextRunner.withUserConfiguration(TestConfiguration.class, ClientConfiguration.class)
				.withBean(DynamoDbConversions.class, () -> conversions)
				.run((context) -> assertThat(context.getBean(DynamoDbConversions.class)).isSameAs(conversions));
	}

	@Configuration(proxyBeanMethods = false)
	@AutoConfigurationPackage
	static class TestConfiguration {

	}

	@Configuration(proxyBeanMethods = false)
	@EntityScan(basePackageClasses = TestEntity.class)
	static class EntityScanConfiguration {

	}

	@Configuration(proxyBeanMethods = false)
	static class ClientConfiguration {

		@Bean
		DynamoDbClient dynamoDbClient() {
			return mock(DynamoDbClient.class);
		}

	}

	@Configuration(proxyBeanMethods = false)
	static class UserTemplateConfiguration {

		@Bean
		DynamoDbTemplate dynamoDbTemplate(DynamoDbClient dynamoDbClient, DynamoDbConverter dynamoDbConverter) {
			return new DynamoDbTemplate(dynamoDbClient, dynamoDbConverter);
		}

	}

	@Configuration(proxyBeanMethods = false)
	@EnableDynamoDbRepositories(basePackageClasses = TestEntityRepository.class)
	static class EnableRepositoriesConfiguration {

	}

	@Configuration(proxyBeanMethods = false)
	static class UserDynamoDbConfiguration extends AbstractDynamoDbConfiguration {

		@Bean
		@Override
		public DynamoDbClient dynamoDbClient() {
			return mock(DynamoDbClient.class);
		}

		@Override
		protected String[] getEntityBasePackages() {
			return new String[] { TestEntity.class.getPackageName() };
		}

	}

}

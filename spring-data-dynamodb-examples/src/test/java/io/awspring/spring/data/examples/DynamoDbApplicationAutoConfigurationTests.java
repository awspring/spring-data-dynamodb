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
package io.awspring.spring.data.examples;

import static org.assertj.core.api.Assertions.assertThat;

import io.awspring.spring.data.dynamodb.boot.autoconfigure.DynamoDbRepositoriesAutoConfiguration;
import io.awspring.spring.data.dynamodb.core.DynamoDbOperations;
import io.awspring.spring.data.examples.config.DynamoDbConfig;
import io.awspring.spring.data.examples.repository.CustomerRepository;
import io.awspring.spring.data.examples.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.repository.core.NamedQueries;

/**
 * Verifies that the example application only needs a {@code DynamoDbClient} and gets repositories and the template from
 * auto-configuration.
 *
 * @author Matej Nedic
 * @since 1.1.0
 */
class DynamoDbApplicationAutoConfigurationTests {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(DynamoDbRepositoriesAutoConfiguration.class))
			.withUserConfiguration(TestConfiguration.class);

	@Test
	void autoConfiguresTemplateAndRepositories() {
		this.contextRunner.run((context) -> {
			assertThat(context).hasSingleBean(DynamoDbOperations.class);
			assertThat(context).hasSingleBean(CustomerRepository.class);
			assertThat(context).hasSingleBean(ProductRepository.class);
			assertThat(context.getBeansOfType(NamedQueries.class).values())
					.anyMatch((namedQueries) -> namedQueries.hasQuery("Customer.findNamedByEmail"));
		});
	}

	@Configuration(proxyBeanMethods = false)
	@AutoConfigurationPackage
	@Import(DynamoDbConfig.class)
	static class TestConfiguration {

	}

}

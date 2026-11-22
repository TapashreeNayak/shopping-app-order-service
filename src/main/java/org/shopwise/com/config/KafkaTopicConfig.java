package org.shopwise.com.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.shopwise.com.utils.KafkaConfigProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

        @Bean
        public NewTopic orderCreatedTopic() {
            return TopicBuilder
                    .name(KafkaConfigProperties.ORDER_CREATED_TOPIC)
                    .partitions(3)
                    .replicas(1)
                    .build();
        }


}

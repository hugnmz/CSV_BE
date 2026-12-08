package com.chosinhvien.backend.common.config;


import org.springframework.context.annotation.Configuration;
import org.springframework.data.elasticsearch.repository.config.EnableElasticsearchRepositories;

@Configuration
@EnableElasticsearchRepositories(basePackages = "com.chosinhvien.backend.listing.repository")
public class ElasticsearchConfig {
}

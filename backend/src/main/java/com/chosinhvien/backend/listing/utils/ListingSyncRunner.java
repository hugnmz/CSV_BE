package com.chosinhvien.backend.listing.utils;

import com.chosinhvien.backend.listing.common.MarketPostStatus;
import com.chosinhvien.backend.listing.entity.MarketPost;
import com.chosinhvien.backend.listing.repository.MarketPostRepository;
import com.chosinhvien.backend.listing.repository.MarketPostSearchRepository;
import com.chosinhvien.backend.listing.service.ElasticsearchSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class ListingSyncRunner implements CommandLineRunner {

    private final MarketPostRepository marketPostRepository;
    private final MarketPostSearchRepository marketPostSearchRepository;
    private final ElasticsearchSyncService elasticsearchSyncService;

    @Override
    public void run(String... args) throws Exception {
        List<MarketPost> marketPostList = marketPostRepository.findAllForIndexingByStatus(MarketPostStatus.ACTIVE);
        try {
            marketPostSearchRepository.deleteAll();
            log.info("ListingSyncRunner: Cleared stale documents from Elasticsearch index");
        } catch (Exception e) {
            log.warn("ListingSyncRunner: Could not clear Elasticsearch index before sync: {}", e.getMessage());
        }
        log.info("ListingSyncRunner: Found {} active listings to sync to Elasticsearch", marketPostList.size());
        marketPostList.forEach(elasticsearchSyncService::indexPost);
    }
}

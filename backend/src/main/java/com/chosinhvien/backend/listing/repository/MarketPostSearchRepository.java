package com.chosinhvien.backend.listing.repository;

import com.chosinhvien.backend.listing.document.MarketPostDocument;
import com.chosinhvien.backend.listing.entity.MarketPost;
import org.springframework.data.elasticsearch.repository.ElasticsearchRepository;

import java.util.List;

public interface MarketPostSearchRepository extends ElasticsearchRepository<MarketPostDocument, String> {
    void deleteByIdIn(List<String> ids);
}

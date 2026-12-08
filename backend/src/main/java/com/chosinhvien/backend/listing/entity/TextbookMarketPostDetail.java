package com.chosinhvien.backend.listing.entity;

import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

@Entity
@Table(name = "textbook_market_post_details")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TextbookMarketPostDetail {

    @Id
    @Column(name = "market_post_id", nullable = false)
    private UUID marketPostId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "market_post_id")
    private MarketPost marketPost;

    @Column(name = "course_code", length = 50)
    private String courseCode;

    @Column(name = "lecturer_name", length = 150)
    private String lecturerName;

    @Column(length = 50)
    private String edition;
}

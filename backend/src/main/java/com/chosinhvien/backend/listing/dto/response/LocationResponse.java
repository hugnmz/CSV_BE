package com.chosinhvien.backend.listing.dto.response;

import lombok.*;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LocationResponse {

    private UUID id;
    private UUID schoolId;
    private String name;
    private String address;
}

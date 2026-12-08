package com.chosinhvien.backend.auth.mapper;

import com.chosinhvien.backend.auth.dto.response.UserProfileResponse;
import com.chosinhvien.backend.auth.entity.Role;
import com.chosinhvien.backend.auth.entity.User;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

import java.util.Set;
import java.util.stream.Collectors;

@Mapper(componentModel = "spring")
public interface UserMapper {
    @Mapping(target = "schoolCode", source = "school.code")
    @Mapping(target = "schoolName", source = "school.name")
    @Mapping(target = "roles", source = "roles", qualifiedByName = "mapRolesToStrings")
    UserProfileResponse toUserProfile(User user);
    @Named("mapRolesToStrings")
    default Set<String> mapRolesToStrings(Set<Role> roles) {
        if (roles == null) {
            return null;
        }
        return roles.stream()
                .map(Role::getCode)
                .collect(Collectors.toSet());
    }
}

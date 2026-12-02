package com.orthonik.backend.modules.user.mapper;

import com.orthonik.backend.modules.user.dto.UserResponse;
import com.orthonik.backend.modules.user.entity.User;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface UserMapper {

    UserResponse toResponse(User user);
}
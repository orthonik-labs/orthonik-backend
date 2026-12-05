package com.orthonik.backend.modules.transaction.mapper;

import com.orthonik.backend.modules.transaction.dto.TransactionResponse;
import com.orthonik.backend.modules.transaction.entity.Transaction;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface TransactionMapper {

    @Mapping(target = "amount", expression = "java(transaction.getAmount().setScale(4).toPlainString())")
    TransactionResponse toResponse(Transaction transaction);
}
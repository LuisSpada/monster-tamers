package com.monstertamers.auth.internal.persistence;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@Converter
@RequiredArgsConstructor
public class EmailEncryptionConverter implements AttributeConverter<String, String> {

    private final EmailCryptoService emailCryptoService;

    @Override
    public String convertToDatabaseColumn(String attribute) {
        return emailCryptoService.encrypt(attribute);
    }

    @Override
    public String convertToEntityAttribute(String dbData) {
        return emailCryptoService.decrypt(dbData);
    }
}
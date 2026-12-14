package com.cdms.core.ingestion.excel;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(
        ExcelUploadProperties.class
)
public class ExcelUploadConfig {
}
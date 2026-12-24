package org.glimpse.translate;

interface IGlimpseTranslationProvider {
    int getApiVersion();
    String getProviderName();
    List<String> getSupportedLanguageCodes();
    String translate(String text, String sourceLang, String targetLang);
}

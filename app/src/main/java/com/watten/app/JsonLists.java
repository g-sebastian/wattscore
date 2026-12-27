package com.watten.app;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;

/**
 * Liest JSON-Listen Eintrag fuer Eintrag. Ein einzelner kaputter Eintrag
 * wird uebersprungen und gezaehlt, statt die ganze Liste unbrauchbar zu machen.
 */
public final class JsonLists {

    public static class Result<T> {
        public final List<T> items = new ArrayList<>();
        public int damaged = 0;
    }

    private JsonLists() {
    }

    public static <T> Result<T> parse(String json, Class<T> type) {
        if (json == null) {
            return new Result<>();
        }
        try {
            return parse(JsonParser.parseString(json), type);
        } catch (RuntimeException e) {
            Result<T> result = new Result<>();
            result.damaged = 1;
            return result;
        }
    }

    public static <T> Result<T> parse(JsonElement json, Class<T> type) {
        Result<T> result = new Result<>();
        if (json == null || !json.isJsonArray()) {
            result.damaged = 1;
            return result;
        }
        Gson gson = new Gson();
        for (JsonElement element : json.getAsJsonArray()) {
            T item = null;
            try {
                // Ueber den Text statt direkt aus dem Element: nur so lehnt Gson
                // krumme Punktzahlen wie 7.5 ab, statt sie still abzuschneiden.
                item = gson.fromJson(element.toString(), type);
            } catch (RuntimeException ignored) {
                // wird unten als beschaedigt gezaehlt
            }
            if (item == null) {
                result.damaged++;
            } else {
                result.items.add(item);
            }
        }
        return result;
    }
}

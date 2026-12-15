package com.ap0stole.sheetsmith.services.recipe;

import com.ap0stole.sheetsmith.domain.dto.PlanStepDto;
import org.apache.poi.ss.util.CellReference;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Carries a saved plan over to another file: columns are found again by their titles, and ranges that
 * ran to the last row run to the new last row. Whatever cannot be carried over for certain is refused,
 * because a plan applied to the wrong column does its damage quietly.
 */
final class RecipeRemapper {

    /** The plan does not fit this file; the message says why, in words for the person. */
    static final class DoesNotFit extends RuntimeException {
        DoesNotFit(String message) {
            super(message);
        }
    }

    private static final Pattern REFERENCE = Pattern.compile(
            "(?<![A-Za-z0-9_.])(\\$?)([A-Z]{1,3})(\\$?)(\\d+)(?::(\\$?)([A-Z]{1,3})(\\$?)(\\d+))?(?![A-Za-z0-9_(])"
                    + "|(?<![A-Za-z0-9_.$])(\\$?)([A-Z]{1,3}):(\\$?)([A-Z]{1,3})(?![A-Za-z0-9_(])");
    private static final Pattern QUOTED = Pattern.compile("\"[^\"]*\"");

    private final List<SheetShape> saved;
    private final List<SheetShape> current;

    RecipeRemapper(List<SheetShape> saved, List<SheetShape> current) {
        this.saved = saved;
        this.current = current;
    }

    List<PlanStepDto> remap(List<PlanStepDto> steps) {
        if (moved() && steps.stream().anyMatch(s -> s.type().contains("COLUMN")
                && (s.type().contains("INSERT") || s.type().contains("DELETE")))) {
            throw new DoesNotFit("The columns are laid out differently here, and this recipe inserts or "
                    + "deletes columns, so its later steps cannot be placed for certain.");
        }
        List<PlanStepDto> result = new ArrayList<>();
        for (PlanStepDto step : steps) {
            Map<String, Object> properties = step.properties() == null ? Map.of() : step.properties();
            result.add(new PlanStepDto(step.index(), step.type(), object(properties), null));
        }
        return result;
    }

    private Map<String, Object> object(Map<?, ?> properties) {
        int sheet = sheetOf(properties.get("sheetName"), properties.get("sheetIndex"));
        int source = properties.get("sourceSheet") == null ? sheet : sheetOf(properties.get("sourceSheet"), null);
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : properties.entrySet()) {
            String key = String.valueOf(entry.getKey());
            result.put(key, value(key, entry.getValue(), key.startsWith("source") ? source : sheet));
        }
        return result;
    }

    private Object value(String key, Object value, int sheet) {
        if (value == null) return null;
        String name = key.toLowerCase(Locale.ROOT);
        if (name.equals("sheetname") || name.equals("sourcesheet") || name.equals("targetsheet")) {
            return renamed(String.valueOf(value));
        }
        if (value instanceof Map<?, ?> map) return object(map);
        if (value instanceof List<?> list && !name.equals("columns")) {
            return list.stream().map(item -> value(key, item, sheet)).toList();
        }
        if (value instanceof String text
                && (name.endsWith("range") || name.equals("cell") || name.endsWith("cell") || name.equals("formula"))) {
            return references(text, sheet);
        }
        if (name.endsWith("columnindex") && value instanceof Number index) {
            return column(sheet, index.intValue());
        }
        // A number under "columns" counts columns (how many to freeze); it does not name one.
        if (name.equals("columns") && value instanceof Number) return value;
        // Keys whose meaning differs from action to action are only safe while nothing has moved.
        if ((name.endsWith("column") || name.equals("columns") || name.startsWith("repeatheader")) && moved()) {
            throw new DoesNotFit("The columns are laid out differently here, and a step refers to one "
                    + "in a way that cannot be moved (" + key + ").");
        }
        return value;
    }

    private String references(String text, int sheet) {
        if (moved() && text.contains("!")) {
            throw new DoesNotFit("A step points at another sheet from inside a formula, which cannot be moved.");
        }
        StringBuilder result = new StringBuilder();
        Matcher quoted = QUOTED.matcher(text);
        int from = 0;
        while (quoted.find()) {
            result.append(plain(text.substring(from, quoted.start()), sheet)).append(quoted.group());
            from = quoted.end();
        }
        return result.append(plain(text.substring(from), sheet)).toString();
    }

    private String plain(String text, int sheet) {
        return REFERENCE.matcher(text).replaceAll(match -> {
            if (match.group(10) != null) {
                int[] span = span(sheet, index(match.group(10)), index(match.group(12)));
                return Matcher.quoteReplacement(match.group(9) + letter(span[0]) + ":" + match.group(11) + letter(span[1]));
            }
            int first = index(match.group(2));
            if (match.group(6) == null) {
                return Matcher.quoteReplacement(match.group(1) + letter(column(sheet, first))
                        + match.group(3) + row(sheet, Integer.parseInt(match.group(4))));
            }
            int[] span = span(sheet, first, index(match.group(6)));
            return Matcher.quoteReplacement(match.group(1) + letter(span[0]) + match.group(3)
                    + row(sheet, Integer.parseInt(match.group(4))) + ":"
                    + match.group(5) + letter(span[1]) + match.group(7)
                    + row(sheet, Integer.parseInt(match.group(8))));
        });
    }

    /** A block of columns has to stay one block; the whole table stays the whole table. */
    private int[] span(int sheet, int first, int last) {
        int savedLast = saved.get(sheet).titles().size() - 1;
        int currentLast = target(sheet).titles().size() - 1;
        if (first == 0 && last == savedLast) return new int[]{0, currentLast};
        int low = Integer.MAX_VALUE;
        int high = -1;
        for (int c = first; c <= last; c++) {
            int mapped = column(sheet, c);
            low = Math.min(low, mapped);
            high = Math.max(high, mapped);
        }
        if (high - low != last - first) {
            throw new DoesNotFit("Columns " + letter(first) + " to " + letter(last)
                    + " are no longer next to each other in this file.");
        }
        return new int[]{low, high};
    }

    private int column(int sheet, int index) {
        List<String> before = saved.get(sheet).titles();
        List<String> now = target(sheet).titles();
        // A column to the right of the table (a new total, say) stays that far to the right of it.
        if (index >= before.size()) return Math.max(0, index - before.size() + now.size());
        String title = before.get(index);
        if (title.isEmpty()) return index;
        int occurrence = 0;
        for (int i = 0; i < index; i++) {
            if (before.get(i).equalsIgnoreCase(title)) occurrence++;
        }
        for (int i = 0; i < now.size(); i++) {
            if (now.get(i).equalsIgnoreCase(title) && occurrence-- == 0) return i;
        }
        throw new DoesNotFit("This file has no column called \"" + title + "\".");
    }

    /** 1-based, as written in a reference. */
    private int row(int sheet, int number) {
        int before = saved.get(sheet).lastRow() + 1;
        int now = target(sheet).lastRow() + 1;
        return number >= before ? number - before + now : number;
    }

    private boolean moved() {
        for (int s = 0; s < saved.size(); s++) {
            List<String> before = saved.get(s).titles();
            if (before.isEmpty()) continue;
            List<String> now = target(s).titles();
            if (now.size() != before.size()) return true;
            for (int c = 0; c < before.size(); c++) {
                if (!before.get(c).equalsIgnoreCase(now.get(c))) return true;
            }
        }
        return false;
    }

    /** The sheet of this file that stands where the saved one stood: by name, else by position. */
    private SheetShape target(int sheet) {
        SheetShape wanted = saved.get(sheet);
        SheetShape found = current.stream().filter(s -> s.name().equalsIgnoreCase(wanted.name())).findFirst()
                .orElseGet(() -> sheet < current.size() ? current.get(sheet) : null);
        if (found == null) {
            throw new DoesNotFit("This file has no sheet \"" + wanted.name() + "\".");
        }
        if (found.headerRow() != wanted.headerRow()) {
            throw new DoesNotFit("The column titles on \"" + found.name() + "\" are on a different row.");
        }
        return found;
    }

    private int sheetOf(Object name, Object index) {
        if (name != null) {
            for (int s = 0; s < saved.size(); s++) {
                if (saved.get(s).name().equalsIgnoreCase(String.valueOf(name))) return s;
            }
        }
        if (index instanceof Number number && number.intValue() >= 0 && number.intValue() < saved.size()) {
            return number.intValue();
        }
        return 0;
    }

    private String renamed(String name) {
        for (int s = 0; s < saved.size(); s++) {
            if (saved.get(s).name().equalsIgnoreCase(name)) return target(s).name();
        }
        return name;
    }

    private static int index(String letters) {
        return CellReference.convertColStringToIndex(letters);
    }

    private static String letter(int index) {
        return CellReference.convertNumToColString(index);
    }
}

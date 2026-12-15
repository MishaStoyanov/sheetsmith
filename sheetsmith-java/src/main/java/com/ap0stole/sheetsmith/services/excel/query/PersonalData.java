package com.ap0stole.sheetsmith.services.excel.query;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Finds the columns that hold data about people: addresses, phones, account and card numbers, and
 * what a title announces. Plain rules over the cells. It knows shapes, so a name or an address
 * written in a free text column is beyond it.
 */
public final class PersonalData {

    public enum Kind { EMAIL, PHONE, IBAN, CARD, DOCUMENT, BIRTH_DATE, SALARY }

    /** @param title the column's title, or {@code (column C)} when that does not tell it apart */
    public record Found(String sheet, String title, String letter, Kind kind) {
    }

    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+");
    private static final Pattern IBAN = Pattern.compile("[A-Z]{2}\\d{2}[A-Z0-9]{11,30}");
    private static final Pattern PHONE = Pattern.compile("\\+?\\d[\\d\\s().-]{7,18}\\d");

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern PHONE_TITLE = Pattern.compile(".*(phone|mobile|\\btel\\b|телефон|моб).*", FLAGS);
    private static final Pattern CARD_TITLE = Pattern.compile(".*(card|карт).*", FLAGS);
    private static final Pattern DOCUMENT_TITLE = Pattern.compile(
            ".*(passport|\\bssn\\b|social security|tax ?(id|number)|national id|driver.?s? licen|паспорт|іпн|рнокпп|\\bинн\\b|снилс).*", FLAGS);
    private static final Pattern BIRTH_TITLE = Pattern.compile(
            ".*(birth|\\bdob\\b|народж|рожден).*", FLAGS);
    private static final Pattern SALARY_TITLE = Pattern.compile(
            ".*(salary|\\bwages?\\b|payroll|зарплат|оклад).*", FLAGS);

    private PersonalData() {
    }

    public static List<Found> in(XSSFWorkbook workbook) {
        List<Found> found = new ArrayList<>();
        for (SheetTables.Table table : SheetTables.read(workbook)) {
            for (int c = 0; c < table.columns().size(); c++) {
                SheetTables.Column column = table.columns().get(c);
                Kind kind = kind(table, c, column.name());
                if (kind != null) {
                    // Untitled, or one of several titled alike: the name is made up and not in the file.
                    boolean made = column.name().equals("column_" + column.letter()) || column.name().matches(".*_\\d+");
                    found.add(new Found(table.name(), made ? "(column " + column.letter() + ")" : column.name(),
                            column.letter(), kind));
                }
            }
        }
        return found;
    }

    private static Kind kind(SheetTables.Table table, int index, String title) {
        int filled = 0;
        int emails = 0;
        int ibans = 0;
        int cards = 0;
        int phones = 0;
        for (Object[] row : table.rows()) {
            if (row[index] == null) {
                continue;
            }
            filled++;
            String text = String.valueOf(row[index]).strip();
            emails += EMAIL.matcher(text).find() ? 1 : 0;
            ibans += isIban(text) ? 1 : 0;
            cards += isCard(text) ? 1 : 0;
            phones += PHONE.matcher(text).matches() ? 1 : 0;
        }
        if (filled == 0) {
            return null;
        }
        // One address among many notes is enough to give a person away; the checksums make a chance
        // match rare, but long order numbers pass the card one every tenth time.
        if (emails > 0) return Kind.EMAIL;
        if (ibans > 0) return Kind.IBAN;
        if (cards * 10 >= filled * (CARD_TITLE.matcher(title).matches() ? 3 : 8)) return Kind.CARD;
        if (phones > 0 && PHONE_TITLE.matcher(title).matches()) return Kind.PHONE;
        if (phones * 2 >= filled && writtenAsPhone(table, index)) return Kind.PHONE;
        if (DOCUMENT_TITLE.matcher(title).matches()) return Kind.DOCUMENT;
        if (BIRTH_TITLE.matcher(title).matches()) return Kind.BIRTH_DATE;
        return SALARY_TITLE.matcher(title).matches() ? Kind.SALARY : null;
    }

    /** Bare digits are as likely an order number; a plus or brackets say it is a phone. */
    private static boolean writtenAsPhone(SheetTables.Table table, int index) {
        return table.rows().stream().map(row -> row[index]).filter(String.class::isInstance).map(String::valueOf)
                .anyMatch(text -> text.strip().startsWith("+") || text.matches(".*\\(\\d{2,4}\\).*"));
    }

    private static boolean isIban(String text) {
        String iban = text.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        if (!IBAN.matcher(iban).matches()) {
            return false;
        }
        StringBuilder digits = new StringBuilder();
        (iban.substring(4) + iban.substring(0, 4)).chars()
                .forEach(c -> digits.append(Character.getNumericValue(c)));
        return new BigInteger(digits.toString()).mod(BigInteger.valueOf(97)).intValue() == 1;
    }

    private static boolean isCard(String text) {
        String digits = text.replaceAll("[\\s-]", "");
        if (!digits.matches("[2-6]\\d{12,18}")) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < digits.length(); i++) {
            int digit = digits.charAt(digits.length() - 1 - i) - '0';
            int doubled = i % 2 == 0 ? digit : digit * 2;
            sum += doubled > 9 ? doubled - 9 : doubled;
        }
        return sum % 10 == 0;
    }
}

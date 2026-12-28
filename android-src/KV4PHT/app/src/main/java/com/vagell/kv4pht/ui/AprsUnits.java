package com.vagell.kv4pht.ui;

import androidx.core.text.util.LocalePreferences;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * The units of the APRS list (ADR-0055). The system decides by its region, where Britain mixes them;
 * pressure is in hPa everywhere. Values come as the packets report them: °F, mph, inches.
 */
public enum AprsUnits {
    SYSTEM, METRIC, IMPERIAL;

    private static final double KILOMETRES_PER_MILE = 1.609344;

    /** As the setting stores it. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static AprsUnits of(String key) {
        for (AprsUnits units : values()) {
            if (units.key().equals(key)) return units;
        }
        return SYSTEM;
    }

    public String temperature(double fahrenheit, Locale locale) {
        // The system's own choice of a temperature unit counts, also a Kelvin.
        String system = this == SYSTEM ? LocalePreferences.getTemperatureUnit(locale) : null;
        if (this == SYSTEM && LocalePreferences.TemperatureUnit.KELVIN.equals(system)) {
            return number(APRSAdapter.fahrenheitToKelvin(fahrenheit), 1, locale) + " K";
        }
        return usesCelsius(locale)
            ? number(APRSAdapter.fahrenheitToCelsius(fahrenheit), 1, locale) + " °C"
            : number(fahrenheit, 1, locale) + " °F";
    }

    public String speed(double mph, Locale locale) {
        return usesKilometres(locale)
            ? number(mph * KILOMETRES_PER_MILE, 0, locale) + " km/h"
            : number(mph, 0, locale) + " mph";
    }

    public String distance(double meters, Locale locale) {
        return usesKilometres(locale)
            ? number(meters / 1000, 1, locale) + " km"
            : number(meters / 1000 / KILOMETRES_PER_MILE, 1, locale) + " mi";
    }

    public String rain(double inches, Locale locale) {
        return usesCelsius(locale) ? number(inches * 25.4, 1, locale) + " mm" : number(inches, 1, locale) + " in";
    }

    public String snow(double inches, Locale locale) {
        return usesCelsius(locale) ? number(inches * 2.54, 1, locale) + " cm" : number(inches, 1, locale) + " in";
    }

    private boolean usesCelsius(Locale locale) {
        if (this != SYSTEM) return this == METRIC;
        return !LocalePreferences.TemperatureUnit.FAHRENHEIT.equals(LocalePreferences.getTemperatureUnit(locale));
    }

    private boolean usesKilometres(Locale locale) {
        return this == METRIC || (this == SYSTEM && !APRSAdapter.usesMilesPerHour(locale));
    }

    static String number(double value, int digits, Locale locale) {
        DecimalFormat format = new DecimalFormat(digits == 0 ? "0" : "0.#", DecimalFormatSymbols.getInstance(locale));
        return format.format(value);
    }
}

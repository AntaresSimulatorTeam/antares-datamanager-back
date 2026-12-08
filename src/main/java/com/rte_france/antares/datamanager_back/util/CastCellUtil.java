package com.rte_france.antares.datamanager_back.util;

import com.rte_france.antares.datamanager_back.exception.BusinessException;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.util.List;

@Slf4j
@UtilityClass
public class CastCellUtil {
    private static final String ERROR_CELL_VALUE_NOT_NUMERIC = "The value ''{0}'' in column ''{1}'' at row {2} is not numeric";
    private static final String ERROR_INVALID_BIG_DECIMAL_VALUE_AT_ROW = "Invalid BigDecimal value for column ''{0}'' at row {1}: {2}";

    public static Integer castInt(Object cellValue) {
        if (cellValue == null) return null;
        else if (cellValue instanceof Number n) {
            return n.intValue();
        }
        return null; // couvrir les autres types
    }

    public static Integer castBooleanToInt(Object cellValue) {
        if (!(cellValue instanceof Boolean)) {
            return null;
        }
        return Boolean.TRUE.equals(cellValue) ? 1 : 0;
    }

    public static String castString(Object o) {
        return o == null ? null : String.valueOf(o);
    }

   public static Double castDouble(Object o, String columnName,int rowNum) {
        if (o == null) return null;
        try {
            java.math.BigDecimal bd;
            if (o instanceof Number n) {
                bd = java.math.BigDecimal.valueOf(n.doubleValue());
            } else {
                bd = new java.math.BigDecimal(String.valueOf(o));
            }
            bd = bd.setScale(2, java.math.RoundingMode.HALF_UP);
            return bd.doubleValue();
        } catch (NumberFormatException e) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(o.toString(), columnName, Integer.toString(rowNum+1)))
                    .message(ERROR_CELL_VALUE_NOT_NUMERIC)
                    .build();
        }
    }
    public BigDecimal castBigDecimal(Object value, String columnName, int rowNum) {
        if (value == null || value instanceof String string && string.isEmpty()) {
            return null;
        }
        if (value instanceof BigDecimal castValue) {
            return castValue;
        }
        if (value instanceof Double castValue) {
            return BigDecimal.valueOf(castValue);
        }
        if (value instanceof Number castValue) {
            return BigDecimal.valueOf((castValue).doubleValue());
        }
        if (value instanceof String castValue) {
            try {
                return new BigDecimal(castValue);
            } catch (NumberFormatException e) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(columnName, Integer.toString(rowNum), value.toString()))
                        .message(ERROR_INVALID_BIG_DECIMAL_VALUE_AT_ROW)
                        .build();
            }
        }
        throw BusinessException.builder()
                .errorMessageArguments(List.of(columnName, Integer.toString(rowNum), value.toString()))
                .message(ERROR_INVALID_BIG_DECIMAL_VALUE_AT_ROW)
                .build();
    }
}

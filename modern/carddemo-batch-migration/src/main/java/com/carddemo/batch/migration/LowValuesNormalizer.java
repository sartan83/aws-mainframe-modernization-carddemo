package com.carddemo.batch.migration;

import com.carddemo.data.codec.EbcdicCodec;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.PropertyAccessorFactory;

import java.beans.PropertyDescriptor;

/**
 * PostgreSQL text columns cannot hold X'00'. Alphanumeric fields that carry LOW-VALUES in the export
 * file (e.g. ACCT-ADDR-ZIP / ACCT-GROUP-ID in the legacy sample) are normalized to spaces, the same
 * convention used by the IMS unload codec, and right-trimmed like any other decoded PIC X field.
 */
public final class LowValuesNormalizer {

    private LowValuesNormalizer() {
    }

    /** Returns the number of String properties that were changed. */
    public static int normalize(Object entity) {
        BeanWrapper bean = PropertyAccessorFactory.forBeanPropertyAccess(entity);
        int changed = 0;
        for (PropertyDescriptor pd : bean.getPropertyDescriptors()) {
            String name = pd.getName();
            if (pd.getPropertyType() != String.class || !bean.isReadableProperty(name)
                    || !bean.isWritableProperty(name)) {
                continue;
            }
            Object value = bean.getPropertyValue(name);
            if (value instanceof String s && s.indexOf(EbcdicCodec.LOW_VALUES_CHAR) >= 0) {
                bean.setPropertyValue(name, EbcdicCodec.trimRight(s.replace(EbcdicCodec.LOW_VALUES_CHAR, ' ')));
                changed++;
            }
        }
        return changed;
    }
}

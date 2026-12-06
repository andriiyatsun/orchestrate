package genius.project.orchestrate.common.logging;

import ch.qos.logback.classic.pattern.ThrowableProxyConverter;
import ch.qos.logback.classic.spi.IThrowableProxy;

/**
 * Друкує стек винятку з тими самими масками, що й {@link SensitiveDataMaskingConverter}: повідомлення
 * винятків і їхніх причин не виносять у лог email чи JWT.
 */
public class SensitiveDataMaskingThrowableConverter extends ThrowableProxyConverter {

    @Override
    protected String throwableProxyToString(IThrowableProxy throwableProxy) {
        return SensitiveDataMaskingConverter.mask(super.throwableProxyToString(throwableProxy));
    }
}

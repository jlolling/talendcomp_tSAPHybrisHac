package de.jlo.talendcomp.hac;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.math.BigDecimal;

import org.junit.Test;

import de.jlo.talendcomp.hac.impex.ImpexDataLine;
import de.jlo.talendcomp.hac.impex.ImpexImportError;

public class TestImpexImportError {

	private static ImpexImportError error(Object correlationKey) {
		ImpexDataLine line = new ImpexDataLine();
		line.setContent(";4711;Screw");
		line.setCorrelationKey("key", correlationKey);
		ImpexImportError error = new ImpexImportError();
		error.setDataLine(line);
		return error;
	}

	/**
	 * The keys are used to find the incoming record, so they must not be changed
	 */
	@Test
	public void testCorrelationKeys() throws Exception {
		assertEquals("1234567", error(1234567).getOutputValueAsString("key", true));
		assertEquals("12345.6789", error(12345.6789d).getOutputValueAsString("key", true));
		assertEquals(new BigDecimal("0.1"), error(0.1d).getOutputValueAsBigDecimal("key", true));
		assertEquals(Long.valueOf(99999999999L), error(99999999999L).getOutputValueAsLong("key", true));
		assertThrows(Exception.class, () -> error(99999999999L).getOutputValueAsInteger("key", true));
	}

}

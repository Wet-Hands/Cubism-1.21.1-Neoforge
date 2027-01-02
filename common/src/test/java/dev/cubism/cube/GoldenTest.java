package dev.cubism.cube;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

/** The cube math of the backport gives the results of upstream Cubism on Minecraft 26.3. */
class GoldenTest {
	private static final double TOLERANCE = 1.0E-6;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void matchesUpstream() throws IOException {
		List<String> expected;
		try (var in = new BufferedReader(new InputStreamReader(new GZIPInputStream(
				Objects.requireNonNull(GoldenTest.class.getResourceAsStream("/golden.txt.gz"))), StandardCharsets.UTF_8))) {
			expected = in.lines().toList();
		}
		List<String> actual;
		SeamLayout.upstreamSpace = true;
		try {
			actual = GoldenValues.generate();
		} finally {
			SeamLayout.upstreamSpace = false;
		}
		int wrong = 0;
		StringBuilder first = new StringBuilder();
		for (int i = 0; i < Math.min(expected.size(), actual.size()); i++) {
			if (!same(expected.get(i), actual.get(i)) && wrong++ < 10) {
				first.append("\n upstream: ").append(expected.get(i)).append("\n backport: ").append(actual.get(i));
			}
		}
		if (wrong > 0) {
			fail(wrong + " lines differ from upstream, first ones:" + first);
		}
		assertEquals(expected.size(), actual.size(), "number of results");
	}

	private static boolean same(String a, String b) {
		if (a.equals(b)) {
			return true;
		}
		String[] x = a.split(" ");
		String[] y = b.split(" ");
		if (x.length != y.length) {
			return false;
		}
		for (int i = 0; i < x.length; i++) {
			if (!x[i].equals(y[i])) {
				try {
					if (!(Math.abs(Double.parseDouble(x[i]) - Double.parseDouble(y[i])) <= TOLERANCE)) {
						return false;
					}
				} catch (NumberFormatException e) {
					return false;
				}
			}
		}
		return true;
	}
}

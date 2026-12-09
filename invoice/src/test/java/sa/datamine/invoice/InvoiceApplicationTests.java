package sa.datamine.invoice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

/** The application starts on the CI database. The Entra ID values are fake: nothing calls Microsoft at start-up. */
@SpringBootTest
@TestPropertySource(properties = {
		"spring.jpa.hibernate.ddl-auto=none",
		"invoice.entra.tenant-id=00000000-0000-0000-0000-000000000000",
		"invoice.entra.client-id=00000000-0000-0000-0000-000000000000",
		"invoice.entra.client-secret=test-only"
})
class InvoiceApplicationTests {

	@Test
	void contextLoads() {
	}

}

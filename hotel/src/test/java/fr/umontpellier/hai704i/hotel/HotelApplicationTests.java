package fr.umontpellier.hai704i.hotel;

import org.junit.jupiter.api.Test;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@AutoConfigureTestGrpcTransport
@ActiveProfiles("test")
class HotelApplicationTests {

	@Test
	void contextLoads() {
	}
}

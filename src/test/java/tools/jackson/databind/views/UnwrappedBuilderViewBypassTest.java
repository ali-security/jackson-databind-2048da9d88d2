package tools.jackson.databind.views;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.annotation.JsonView;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.annotation.JsonPOJOBuilder;
import tools.jackson.databind.testutil.DatabindTestUtil;

import static org.junit.jupiter.api.Assertions.*;

/**
 * [databind#5969] (BuilderBasedDeserializer unwrapped path): @JsonView
 * bypass for regular (non-creator) properties handled by
 * {@code BuilderBasedDeserializer.deserializeUsingPropertyBasedWithUnwrapped()}.
 *
 * A builder with a property-based {@code @JsonCreator} and an {@code @JsonUnwrapped}
 * member routes through a dedicated method whose regular-property buffering branch
 * did not check {@code visibleInView}: a {@code @JsonView(Admin)} property could be
 * populated under a non-Admin view when ordered before the creator completes.
 */
public class UnwrappedBuilderViewBypassTest extends DatabindTestUtil
{
    static class PublicView {}
    static class AdminView extends PublicView {}

    public static class Address {
        @JsonView(PublicView.class)
        public String street;
    }

    @JsonDeserialize(builder = Account.Builder.class)
    public static class Account {
        public final String name, city, password;
        public final Address address;

        Account(Builder b) {
            name = b.name; city = b.city; password = b.password; address = b.address;
        }

        @JsonPOJOBuilder(withPrefix = "")
        public static class Builder {
            private String name, city, password;
            private Address address;

            @JsonCreator
            public Builder(@JsonProperty("name") @JsonView(PublicView.class) String n,
                    @JsonProperty("city") @JsonView(PublicView.class) String c) {
                this.name = n; this.city = c;
            }
            @JsonView(PublicView.class) public Builder name(String n)     { this.name = n; return this; }
            @JsonView(PublicView.class) public Builder city(String c)     { this.city = c; return this; }
            @JsonView(AdminView.class)  public Builder password(String p) { this.password = p; return this; }

            @JsonView(PublicView.class)
            @JsonUnwrapped
            public Builder address(Address a) { this.address = a; return this; }

            public Account build() { return new Account(this); }
        }
    }

    private final ObjectMapper MAPPER = newJsonMapper();

    // Negative control: AdminView populates everything.
    @Test
    public void testAdminView_negativeControl() throws Exception {
        Account a = MAPPER.readerWithView(AdminView.class)
                .forType(Account.class)
                .readValue("{\"name\":\"alice\",\"password\":\"secret\",\"street\":\"Main\",\"city\":\"NY\"}");
        assertEquals("alice", a.name);
        assertEquals("NY", a.city);
        assertEquals("secret", a.password);
        assertNotNull(a.address);
        assertEquals("Main", a.address.street);
    }

    // Formerly failing: "password" ordered BETWEEN the two creator props forces the
    // regular-property buffering branch of the builder unwrapped path. Under PublicView
    // the @JsonView(AdminView) property must remain null.
    @Test
    public void testRegularPropertyHonorsViewInUnwrappedBuilderPath() throws Exception {
        Account a = MAPPER.readerWithView(PublicView.class)
                .forType(Account.class)
                .readValue("{\"name\":\"alice\",\"password\":\"BYPASS\",\"street\":\"Main\",\"city\":\"NY\"}");

        assertEquals("alice", a.name);
        assertEquals("NY", a.city);
        assertNotNull(a.address);
        assertEquals("Main", a.address.street);
        assertNull(a.password,
                "[databind#5969] @JsonView(AdminView) builder property was populated in PublicView " +
                "via the unwrapped property-based-creator path. password = " + a.password);
    }
}

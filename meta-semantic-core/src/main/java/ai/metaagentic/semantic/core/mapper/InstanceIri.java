// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.mapper;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Mints the addresses of instances: {@code {instance base}{scope}/{id}}. One place mints them, so
 * the mapper that writes an instance and a reader that looks it up always agree. It holds only its
 * base and logs nothing.
 *
 * <p>The instance base is a required setting, {@code instanceBase}: an absolute {@code http} or
 * {@code https} IRI that ends in {@code '/'} or {@code '#'}, for example
 * {@code "https://example.org/library/items/"}. A missing or malformed one is refused with an error
 * that names the setting.
 *
 * <p>Every segment, of the scope and of the id, is checked by hand and encoded the same way:
 * <ol>
 *   <li><b>Normalised</b> to Unicode NFC, so canonically equal ids (a precomposed {@code é} and an
 *       {@code e} with a combining accent) are one address;</li>
 *   <li><b>Checked</b>: refused when blank, longer than {@value #MAX_SEGMENT_LENGTH} characters, a dot
 *       segment ({@code .} or {@code ..}, which IRI normalisation would remove) or not well-formed
 *       Unicode text;</li>
 *   <li><b>Encoded</b> as an RFC 3986 path segment, so a space, a {@code '/'}, a {@code '#'} or a
 *       character N-Triples forbids never yields an illegal or ambiguous address.</li>
 * </ol>
 */
public final class InstanceIri {

    /** The name of the setting that holds the instance base. */
    public static final String SETTING = "instanceBase";

    /** The longest segment, in NFC characters, an address takes. */
    public static final int MAX_SEGMENT_LENGTH = 512;

    /** Upper-case hex digits for percent-encoding IRI segments. */
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private static final Pattern IRI_FORBIDDEN = Pattern.compile("[\\s<>\"{}|^`\\\\]");

    private final String base;

    private InstanceIri(String base) {
        this.base = base;
    }

    /**
     * @param instanceBase the base of every instance address
     * @return the minter
     * @throws IllegalArgumentException when the base is missing, not absolute {@code http} or
     *                                  {@code https}, or does not end in {@code '/'} or {@code '#'}
     */
    public static InstanceIri withBase(String instanceBase) {
        if (instanceBase == null || instanceBase.isBlank()) {
            throw new IllegalArgumentException("The setting '" + SETTING + "' is required: the base of every "
                    + "instance address, for example \"https://example.org/library/items/\"");
        }
        String base = instanceBase.trim();
        if (!isAbsoluteHttpIri(base) || !(base.endsWith("/") || base.endsWith("#"))) {
            throw new IllegalArgumentException("The setting '" + SETTING + "' must be an absolute http or "
                    + "https IRI that ends in '/' or '#'; got \"" + instanceBase + "\"");
        }
        return new InstanceIri(base);
    }

    /** @return the instance base */
    public String base() {
        return base;
    }

    /**
     * @param scope where the instance belongs
     * @param id    the instance id, as {@code ABoxMapper.instanceId} gives it
     * @return the instance address {@code {base}{scope}/{id}}
     * @throws IllegalArgumentException when the id breaks a rule of a segment
     */
    public String of(Scope scope, String id) {
        return scopePrefix(scope) + segment(id);
    }

    /**
     * @param scope a scope
     * @return the prefix of every instance address in that scope
     */
    public String scopePrefix(Scope scope) {
        return base + Objects.requireNonNull(scope, "scope").path() + "/";
    }

    /**
     * Names an embedded part under its owner: {@code {owner address}/{part id}}. An id's own
     * {@code '/'} is always encoded, so everything under {@code {owner address}/} is that owner's parts.
     *
     * @param ownerIri the owner's instance address
     * @param partId   the part's id
     * @return the part's address
     * @throws IllegalArgumentException when the id breaks a rule of a segment
     */
    public static String part(String ownerIri, String partId) {
        return Objects.requireNonNull(ownerIri, "ownerIri must not be null") + "/" + segment(partId);
    }

    /** One segment, normalised, checked and encoded as the class comment says. */
    static String segment(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("An address segment must not be null");
        }
        String normalized = Normalizer.normalize(raw, Normalizer.Form.NFC);
        if (normalized.isBlank()) {
            throw new IllegalArgumentException("An address segment must not be blank");
        }
        if (normalized.codePointCount(0, normalized.length()) > MAX_SEGMENT_LENGTH) {
            throw new IllegalArgumentException("An address segment must not be longer than "
                    + MAX_SEGMENT_LENGTH + " characters");
        }
        if (normalized.equals(".") || normalized.equals("..")) {
            throw new IllegalArgumentException("An address segment must not be a dot segment: " + normalized);
        }
        return encodeSegment(normalized);
    }

    private static boolean isAbsoluteHttpIri(String iri) {
        if (IRI_FORBIDDEN.matcher(iri).find()) {
            return false;
        }
        try {
            URI uri = new URI(iri);
            String scheme = uri.getScheme();
            return uri.isAbsolute()
                    && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && uri.getHost() != null && !uri.getHost().isBlank();
        } catch (URISyntaxException e) {
            return false;
        }
    }

    /**
     * Percent-encodes one IRI path segment using the RFC 3986 {@code pchar} rule
     * (path-segment encoding), so legal characters are preserved and only the
     * dangerous ones are escaped. A character passes through verbatim iff it is a
     * {@code pchar}:
     * <ul>
     *   <li>{@code unreserved}: {@code ALPHA / DIGIT / '-' / '.' / '_' / '~'}</li>
     *   <li>{@code sub-delims}: {@code ! $ & ' ( ) * + , ; =}</li>
     *   <li>plus {@code ':'} and {@code '@'}</li>
     * </ul>
     * Everything else is percent-encoded as the upper-case escapes of its UTF-8 bytes —
     * notably the structural path/query/fragment delimiters {@code '/'}, {@code '?'},
     * {@code '#'} (which would otherwise inject path/query/fragment boundaries and spoof
     * identity), every N-Triples IRIREF-forbidden / parser-breakout character (SPACE and
     * all controls {@code U+0000–U+0020}, {@code < > " { } | ^ \ } and backtick),
     * {@code '%'} itself (kept as {@code %25} so encoding stays unambiguous and
     * idempotent), and all non-ASCII ({@code U+0080+}).
     *
     * <p>This is a pure, deterministic function: the same id always maps to the same
     * segment, so re-emission stays idempotent. Preserving {@code '@'} keeps the
     * {@code type@version} IRI shape intact; already-safe ids (e.g. {@code "LOAN_7"},
     * {@code "BOOK_42"}) pass through unchanged.
     */
    private static String encodeSegment(String raw) {
        StringBuilder out = new StringBuilder(raw.length());
        for (byte b : utf8(raw)) {
            int c = b & 0xFF;
            if (isPchar(c)) {
                out.append((char) c);
            } else {
                out.append('%')
                        .append(HEX[c >>> 4])
                        .append(HEX[c & 0x0F]);
            }
        }
        return out.toString();
    }

    /**
     * The UTF-8 bytes of an id, refusing text that is not well-formed UTF-16: an unpaired
     * surrogate has no UTF-8 form, and the default replacement ({@code '?'}) would give it the
     * IRI of another id.
     */
    private static byte[] utf8(String raw) {
        try {
            ByteBuffer bytes = StandardCharsets.UTF_8.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .encode(CharBuffer.wrap(raw));
            byte[] out = new byte[bytes.remaining()];
            bytes.get(out);
            return out;
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException("An instance id must be well-formed Unicode text", e);
        }
    }

    /**
     * RFC 3986 {@code pchar} predicate over a single byte (so any non-ASCII byte,
     * {@code >= 0x80}, is never a {@code pchar} and gets encoded). {@code pchar =
     * unreserved / pct-encoded / sub-delims / ':' / '@'} — here {@code pct-encoded} is
     * produced by the caller, so this only matches the literal-safe characters.
     */
    private static boolean isPchar(int c) {
        // unreserved
        if ((c >= 'A' && c <= 'Z')
                || (c >= 'a' && c <= 'z')
                || (c >= '0' && c <= '9')
                || c == '-' || c == '.' || c == '_' || c == '~') {
            return true;
        }
        // sub-delims  ! $ & ' ( ) * + , ; =   plus  :  @
        switch (c) {
            case '!': case '$': case '&': case '\'': case '(': case ')':
            case '*': case '+': case ',': case ';': case '=':
            case ':': case '@':
                return true;
            default:
                return false;
        }
    }
}

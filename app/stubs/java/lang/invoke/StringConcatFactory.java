package java.lang.invoke;

/** Compile-time stub: D8 desugars string concatenation. */
public final class StringConcatFactory {
    private StringConcatFactory() {}
    public static CallSite makeConcat(MethodHandles.Lookup lookup, String name, MethodType concatType)
            throws StringConcatException { throw new UnsupportedOperationException(); }
    public static CallSite makeConcatWithConstants(MethodHandles.Lookup lookup, String name, MethodType concatType,
            String recipe, Object... constants) throws StringConcatException { throw new UnsupportedOperationException(); }
}

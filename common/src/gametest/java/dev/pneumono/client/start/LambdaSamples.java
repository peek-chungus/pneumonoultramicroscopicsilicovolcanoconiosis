package dev.pneumono.client.start;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.BiFunction;
import java.util.function.BinaryOperator;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;

/** Lambdas of all kinds that Java knows, for {@link KeptLambdasTest}. All that they do ends up in a text, so that two runs can be compared. */
public final class LambdaSamples {
	private static final Supplier<String> IN_FIELD = () -> "in a field";
	private static final Function<String, String> IN_FIELD_TOO = text -> text + " in a field";

	private final List<String> said = new ArrayList<>();
	private int calls;

	public static List<String> run() {
		LambdaSamples samples = new LambdaSamples();
		samples.values(true, (byte) -3, 'x', (short) -300, 70_000, 1L << 40, 1.5F, -2.25, "text", new int[] {4, 5}, new String[][] {{"a"}, {"b", "c"}});
		samples.values(false, (byte) 100, '\uffff', (short) 5, -1, Long.MIN_VALUE, Float.NaN, Double.MAX_VALUE, null, new int[0], new String[][] {{}, {"d"}});
		samples.conversions();
		samples.methods();
		samples.generics();
		samples.many(7);
		samples.identity();
		samples.problems();
		return samples.said;
	}

	private void say(Object what) {
		said.add(String.valueOf(what));
	}

	private void ask(Supplier<?> supplier) {
		say(supplier.get());
	}

	private void ask(IntSupplier supplier) {
		say(supplier.getAsInt());
	}

	/** Every kind of value that a lambda can keep from around it, alone and with others. */
	private void values(boolean z, byte b, char c, short s, int i, long l, float f, double d, String text, int[] numbers, String[][] table) {
		List<Supplier<Object>> all = List.of(() -> z, () -> b, () -> c, () -> s, () -> i, () -> l, () -> f, () -> d, () -> text, () -> numbers.length, () -> table[1][0], () -> calls++,
				() -> l + i, () -> i + l, () -> d + f + l + i, () -> text + z + b + c + s + i + l + f + d + numbers.length + table.length + calls, () -> numbers.length + text, () -> text + calls);
		for (Supplier<Object> one : all) ask(one);
		List<IntUnaryOperator> more = List.of(x -> x + i, x -> x * b, x -> (int) (x + l), x -> (int) (x - l), x -> x + numbers.length, x -> x + table[1].length, x -> x + calls);
		for (IntUnaryOperator one : more) say(one.applyAsInt(11));
		for (int from = 0; from < 3; from++) {
			int start = from;
			Runnable counts = () -> calls += start;
			Runnable speaks = () -> say("round " + start);
			counts.run();
			speaks.run();
		}
		say(IN_FIELD.get() + IN_FIELD_TOO.apply("too"));
	}

	private static int twice(int number) {
		return number * 2;
	}

	private static long next(long number) {
		return number + 1;
	}

	private static double half(double number) {
		return number / 2;
	}

	private static float third(float number) {
		return number / 3;
	}

	private static boolean not(boolean value) {
		return !value;
	}

	private static byte less(byte number) {
		return (byte) (number - 1);
	}

	private static short lower(short number) {
		return (short) (number - 1);
	}

	private int calls() {
		return ++calls;
	}

	private static int sum(int first, long second, double third, Integer fourth) {
		return (int) (first + second + third) + fourth;
	}

	/** Whoever gets a lambda may want another type than its code has. */
	private void conversions() {
		Function<Integer, Integer> boxed = LambdaSamples::twice, alsoBoxed = Math::abs;
		ToIntFunction<Integer> unboxed = LambdaSamples::twice;
		IntFunction<Integer> boxes = LambdaSamples::twice;
		IntUnaryOperator plain = LambdaSamples::twice;
		say(boxed.apply(1) + alsoBoxed.apply(-1) + unboxed.applyAsInt(2) + boxes.apply(3) + plain.applyAsInt(4));
		Function<Long, Long> longs = LambdaSamples::next;
		Function<Double, Double> doubles = LambdaSamples::half;
		Function<Float, Float> floats = LambdaSamples::third;
		Function<Boolean, Boolean> booleans = LambdaSamples::not;
		Function<Byte, Byte> bytes = LambdaSamples::less;
		Function<Short, Short> shorts = LambdaSamples::lower;
		Function<Character, Character> letters = Character::toUpperCase;
		say(longs.apply(5L) + " " + doubles.apply(5.0) + " " + floats.apply(5F) + " " + booleans.apply(false) + " " + bytes.apply((byte) -128) + " " + shorts.apply((short) 7) + " " + letters.apply('q'));
		Predicate<Character> digit = Character::isDigit, letter = Character::isLetter;
		say(digit.test('7') + " " + letter.test('7'));
		Supplier<Object> object = this::calls;
		Supplier<Number> number = this::calls;
		ask(object);
		ask(number);
		Function<Object, String> any = String::valueOf;
		Function<String, Object> length = String::length;
		say(any.apply(null) + length.apply("four"));
		Consumer<String> ignored = said::add;
		Runnable alsoIgnored = this::calls;
		ignored.accept("the answer of this one is ignored");
		alsoIgnored.run();
		// These need a wider number, which Java does by itself.
		LongSupplier wider = this::calls;
		ToDoubleFunction<Integer> widerToo = Integer::intValue;
		Function<Integer, Long> widest = LambdaSamples::next;
		say(wider.getAsLong() + widerToo.applyAsDouble(3) + widest.apply(4));
		Numbers all = LambdaSamples::sum;
		say(all.of(1, 2, 3, 4));
	}

	private interface Numbers {
		int of(Integer first, long second, double third, int fourth);
	}

	private static class Parent {
		protected String name;

		Parent(String name) {
			this.name = name;
		}

		String who() {
			return "parent " + name;
		}
	}

	private static final class Child extends Parent implements Greeter {
		private static int made;

		private Child() {
			this("nobody");
		}

		private Child(String name) {
			super(name);
			Supplier<String> inside = () -> this.name + ++made;
			this.name = inside.get();
		}

		@Override
		String who() {
			Supplier<String> parent = super::who, own = this::secret;
			return parent.get() + own.get();
		}

		private String secret() {
			return " secret " + name;
		}

		private static String shout(Child child, String word) {
			return word.toUpperCase(java.util.Locale.ROOT) + child.secret();
		}

		private final class Inner {
			private final int number;

			private Inner(int number) {
				this.number = number;
			}

			private Supplier<String> deep() {
				return () -> {
					Supplier<Supplier<String>> deeper = () -> () -> name + number + secret();
					return deeper.get().get();
				};
			}
		}
	}

	private interface Greeter {
		default Supplier<String> greet() {
			Supplier<String> own = this::hello;
			return () -> own.get() + general().get();
		}

		private String hello() {
			return "hello from " + ((Parent) this).who();
		}

		static Supplier<String> general() {
			return () -> " and everyone";
		}
	}

	private enum Kind {
		PLUS((a, b) -> a + b), TIMES((a, b) -> a * b), MAX(Math::max), MIN(Integer::min);

		private final BinaryOperator<Integer> work;

		Kind(BinaryOperator<Integer> work) {
			this.work = work;
		}
	}

	private record Pair(String left, int right) {
		static final Comparator<Pair> ORDER = Comparator.comparingInt(Pair::right).thenComparing(Pair::left);
	}

	/** Methods and constructors of all sorts, also ones that only the classes around the lambda may use. */
	private void methods() {
		Supplier<List<String>> list = ArrayList::new;
		Function<String, StringBuilder> builder = StringBuilder::new;
		say(list.get() + builder.apply("built").reverse().toString());
		IntFunction<int[]> array = int[]::new;
		Function<Integer, String[][]> arrays = String[][]::new;
		UnaryOperator<int[]> copy = int[]::clone;
		say(array.apply(3).length + arrays.apply(4).length + copy.apply(new int[5]).length);
		Supplier<Child> child = Child::new;
		Function<String, Child> named = Child::new;
		Function<Child, String> secret = Child::secret, who = Child::who, parent = Parent::who;
		BiFunction<Child, String, String> shout = Child::shout;
		Child one = child.get(), other = named.apply("other");
		say(secret.apply(one) + who.apply(other) + parent.apply(one) + shout.apply(other, "loud"));
		IntFunction<Child.Inner> inner = one.new Inner(0).number == 0 ? number -> other.new Inner(number) : null;
		say(inner.apply(6).deep().get());
		ask(one.greet());
		ask(Greeter.general());
		for (Kind kind : Kind.values()) say(kind.work.apply(6, 7));
		List<Pair> pairs = new ArrayList<>(List.of(new Pair("b", 2), new Pair("a", 2), new Pair("c", 1)));
		pairs.sort(Pair.ORDER.reversed());
		say(pairs);
		Comparator<String> unbound = String::compareToIgnoreCase, bound = Comparator.<String>naturalOrder()::compare;
		say(unbound.compare("a", "B") + bound.compare("b", "a"));
	}

	private static <T extends Comparable<T>> T larger(T one, T other) {
		return one.compareTo(other) > 0 ? one : other;
	}

	private static <T extends CharSequence & Comparable<T>> Function<T, String> both(T word) {
		Function<T, Integer> length = T::length;
		return other -> word.compareTo(other) + " " + length.apply(other);
	}

	/** This one needs a second method for whoever knows it only as a function of anything. */
	private interface Words extends Function<String, String> {
		@Override
		String apply(String word);
	}

	private <T> void generics() {
		BinaryOperator<String> words = LambdaSamples::larger;
		BinaryOperator<Integer> numbers = LambdaSamples::larger, sums = Integer::sum;
		say(words.apply("left", "right") + numbers.apply(3, 2) + sums.apply(3, 2));
		say(both("word").apply("other"));
		Words twice = word -> word + word;
		Function<String, String> known = twice;
		say(known.apply("again "));
		Supplier<String> saved = (Supplier<String> & Serializable) () -> "saved";
		say(saved.get() + (saved instanceof Serializable));
		Function<List<? super Integer>, Object> first = List::getFirst;
		Function<T, T> same = value -> value;
		@SuppressWarnings("unchecked")
		T value = (T) "value";
		say(first.apply(List.of(8)) + " " + same.apply(value));
	}

	/** More of a kind than fit into one class. */
	private void many(int i) {
		IntSupplier[] plain = {() -> 0, () -> 1, () -> 2, () -> 3, () -> 4, () -> 5, () -> 6, () -> 7, () -> 8, () -> 9, () -> 10, () -> 11, () -> 12, () -> 13, () -> 14, () -> 15,
				() -> 16, () -> 17, () -> 18, () -> 19, () -> 20, () -> 21, () -> 22, () -> 23, () -> 24, () -> 25, () -> 26, () -> 27, () -> 28, () -> 29, () -> 30, () -> 31};
		IntSupplier[] more = {() -> i, () -> i + 1, () -> i + 2, () -> i + 3, () -> i + 4, () -> i + 5, () -> i + 6, () -> i + 7, () -> i + 8, () -> i + 9, () -> i + 10, () -> i + 11,
				() -> i + 12, () -> i + 13, () -> i + 14, () -> i + 15, () -> i + 16, () -> i + 17, () -> i + 18, () -> i + 19, () -> i + 20, () -> i + 21, () -> i + 22, () -> i + 23};
		for (IntSupplier one : plain) ask(one);
		for (IntSupplier one : more) ask(one);
	}

	/** A lambda without values from around it is the same object every time. One with values isn't, and no two lambdas are equal. */
	private void identity() {
		Object[] constant = new Object[2], other = new Object[2];
		for (int i = 0; i < 2; i++) {
			int number = i / 2;
			Supplier<Integer> one = () -> 5, two = () -> number;
			constant[i] = one;
			other[i] = two;
		}
		say((constant[0] == constant[1]) + " " + (other[0] == other[1]) + " " + other[0].equals(other[1]) + " " + other[0].equals(other[0]) + " " + constant[0].equals(null));
		for (Object one : new Object[] {constant[0], other[0], other[1]}) {
			say((one.hashCode() == System.identityHashCode(one)) + " " + one.toString().equals(one.getClass().getName() + "@" + Integer.toHexString(one.hashCode())) + " " + Arrays.toString(one.getClass().getInterfaces()));
		}
	}

	private void problems() {
		Callable<String> fails = () -> {
			throw new java.io.IOException("on purpose");
		};
		problem(fails);
		Function<Integer, Integer> number = LambdaSamples::twice;
		@SuppressWarnings({"unchecked", "rawtypes"})
		Callable<Object> wrong = () -> ((Function) number).apply("no number"), none = () -> number.apply(null);
		problem(wrong);
		problem(none);
		String nothing = null;
		problem(() -> {
			Supplier<Integer> length = nothing::length;
			return "it was not noticed that there is no text" + length;
		});
		@SuppressWarnings({"unchecked", "rawtypes"})
		Callable<Object> child = () -> ((Function) (Function<Child, String>) Child::secret).apply(new Parent("no child"));
		problem(child);
	}

	private void problem(Callable<?> work) {
		try {
			say(work.call());
		} catch (Exception e) {
			say(e.getClass() + " " + (e instanceof java.io.IOException ? e.getMessage() : ""));
		}
	}

	private LambdaSamples() {}
}

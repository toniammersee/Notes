package de.toniammersee.notes.core


object Calc {
    private val FUNCS = setOf("sin", "cos", "tan", "asin", "acos", "atan", "ln", "log", "sqrt", "abs")

    /** Wertet z. B. "12+3*(4-1)", "sin(30)", "2^10", "5!" aus. [deg] = Winkel in Grad. Gibt null bei Fehlern zurück. */
    fun eval(src: String, deg: Boolean = true, x: Double? = null): Double? {
        val s = src.replace('×', '*').replace('÷', '/').replace('−', '-').replace(',', '.').replace(" ", "").replace('√', 'q')
        if (s.isEmpty()) return null
        var i = 0
        fun peek(): Char = if (i < s.length) s[i] else '\u0000'
        fun toRad(v: Double) = if (deg) Math.toRadians(v) else v
        fun fromRad(v: Double) = if (deg) Math.toDegrees(v) else v
        fun fact(v: Double): Double {
            if (v < 0 || v != Math.rint(v) || v > 170) error("fact")
            var r = 1.0
            for (k in 2..v.toInt()) r *= k
            return r
        }
        lateinit var expr: () -> Double
        fun primary(): Double {
            val c = peek()
            if (c == '(') {
                i++
                val v = expr()
                if (peek() != ')') error("paren")
                i++
                return v
            }
            if (c == 'π') { i++; return Math.PI }
            if (c.isDigit() || c == '.') {
                val st = i
                while (peek().isDigit() || peek() == '.') i++
                return s.substring(st, i).toDouble()
            }
            if (c.isLetter()) {
                val st = i
                while (peek().isLetter()) i++
                val name = s.substring(st, i)
                if (name == "e") return Math.E
                if (name == "x" && x != null) return x
                val fn = if (name == "q") "sqrt" else name
                if (fn !in FUNCS || peek() != '(') error("name")
                i++
                val a = expr()
                if (peek() != ')') error("paren")
                i++
                return when (fn) {
                    "sin" -> Math.sin(toRad(a))
                    "cos" -> Math.cos(toRad(a))
                    "tan" -> Math.tan(toRad(a))
                    "asin" -> fromRad(Math.asin(a))
                    "acos" -> fromRad(Math.acos(a))
                    "atan" -> fromRad(Math.atan(a))
                    "ln" -> Math.log(a)
                    "log" -> Math.log10(a)
                    "sqrt" -> Math.sqrt(a)
                    else -> Math.abs(a)
                }
            }
            error("num")
        }
        fun postfix(): Double {
            var v = primary()
            while (true) {
                when (peek()) {
                    '!' -> { i++; v = fact(v) }
                    '%' -> { i++; v /= 100.0 }
                    else -> return v
                }
            }
        }
        lateinit var unary: () -> Double
        fun power(): Double {
            val b = postfix()
            if (peek() == '^') { i++; return Math.pow(b, unary()) }
            return b
        }
        unary = {
            if (peek() == '-') { i++; -unary() } else if (peek() == '+') { i++; unary() } else power()
        }
        fun term(): Double {
            var v = unary()
            while (true) {
                val p = peek()
                if (p == '*' || p == '/') {
                    i++
                    val r = unary()
                    v = if (p == '*') v * r else v / r
                } else if (p == '(' || p == 'π' || p.isLetter() || p.isDigit()) {
                    v *= unary() // 2x, 3(x+1), 2sin(x)
                } else break
            }
            return v
        }
        expr = {
            var v = term()
            while (peek() == '+' || peek() == '-') {
                val op = peek(); i++
                val r = term()
                v = if (op == '+') v + r else v - r
            }
            v
        }
        return runCatching {
            val v = expr()
            if (i != s.length || v.isNaN() || v.isInfinite()) null else v
        }.getOrNull()
    }

    fun fmt(v: Double): String {
        if (v == Math.rint(v) && Math.abs(v) < 1e12) return v.toLong().toString()
        if (Math.abs(v) >= 1e12 || Math.abs(v) < 1e-9) return String.format(java.util.Locale.GERMANY, "%.8E", v)
        return String.format(java.util.Locale.GERMANY, "%.9f", v).trimEnd('0').trimEnd(',')
    }
}

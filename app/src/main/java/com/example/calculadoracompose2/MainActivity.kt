package com.example.calculadoracompose2

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    CalculatorScreen()
                }
            }
        }
    }
}

@Composable
private fun CalculatorScreen() {
    val mc = remember { MathContext(16, RoundingMode.HALF_UP) }

    data class CalcState(
        val display: String = "0",       // número que el usuario está editando
        val expression: String = "",     // expresión infija parcial que se construye (usa + - * / y paréntesis)
        val clearOnNext: Boolean = false, // si true, el siguiente dígito reemplaza display
        val error: String? = null         // mensaje de error (si no-nulo indica estado de error)
    )

    var state by remember { mutableStateOf(CalcState()) }

    fun toBD(s: String): BigDecimal = s.toBigDecimalOrNull() ?: BigDecimal.ZERO

    fun fmt(bd: BigDecimal): String {
        val s = bd.stripTrailingZeros().toPlainString()
        return if (s == "-0") "0" else s
    }

    fun setError(message: String) {
        state = state.copy(display = "Error", error = message, clearOnNext = true)
    }

    fun resetIfError() {
        if (state.error != null) state = CalcState()
    }

    // Convierte la expresión interna (usando * y /) a símbolos bonitos para mostrar al usuario
    fun prettyExpression(expr: String): String = expr
        .replace("*", " × ")
        .replace("/", " ÷ ")
        .replace("+", " + ")
        .replace("-", " − ")
        .replace("(", "(")
        .replace(")", ")")
        .trim()

    // Construye el texto de expresión que se muestra encima del display
    fun expressionText(s: CalcState): String {
        if (s.error != null) return s.error
        return when {
            s.expression.isEmpty() -> s.display
            s.expression.last().isDigit() || s.expression.last() == ')' -> prettyExpression(s.expression)
            else -> prettyExpression(s.expression) + " " + s.display
        }
    }

    // -------------------- Construcción de la expresión desde botones --------------------

    fun onDigit(d: Char) {
        if (state.error != null) {
            // reinicia al ingresar un dígito tras un error
            state = CalcState(display = d.toString())
            return
        }
        state = if (state.clearOnNext) {
            state.copy(display = d.toString(), clearOnNext = false)
        } else {
            val newDisplay = if (state.display == "0") d.toString() else state.display + d
            state.copy(display = newDisplay)
        }
    }

    fun onDecimal() {
        if (state.error != null) {
            state = CalcState(display = "0.")
            return
        }
        if (state.clearOnNext) {
            state = state.copy(display = "0.", clearOnNext = false)
        } else if (!state.display.contains(".")) {
            state = state.copy(display = state.display + ".")
        }
    }

    fun onClearAll() {
        state = CalcState()
    }

    fun onDelete() {
        if (state.error != null) return
        if (state.clearOnNext) {
            if (state.expression.isNotEmpty()) {
                state = state.copy(expression = state.expression.dropLast(1))
            }
            return
        }
        val s = state.display
        state = when {
            s.length > 1 -> state.copy(display = s.dropLast(1))
            else -> state.copy(display = "0")
        }
    }

    fun onPercent() {
        if (state.error != null) return
        val value = toBD(state.display)
        val result = value.divide(BigDecimal(100), 12, RoundingMode.HALF_UP)
        state = state.copy(display = fmt(result))
    }

    fun isLastOperatorOrOpenParen(expr: String): Boolean {
        if (expr.isEmpty()) return true
        val c = expr.last()
        return c == '(' || c == '+' || c == '-' || c == '*' || c == '/'
    }

    // Al presionar un operador binario: + - * /
    fun onOperation(opChar: Char) {
        if (state.error != null) return

        // special-case: si el usuario quiere comenzar un número negativo inmediatamente
        // (ej. presionó '(' y luego '-' para indicar -3). Si la expresión termina en '(',
        // interpretar '-' como inicio de número negativo (no como operador binario).
        if (opChar == '-' && (state.expression.isEmpty() || state.expression.last() == '(') && state.clearOnNext) {
            // inicia edición de número con signo negativo
            state = state.copy(display = "-0", clearOnNext = false)
            return
        }

        // Si el usuario está cambiando de operador (clearOnNext == true), reemplazamos
        if (state.clearOnNext) {
            if (state.expression.isEmpty()) {
                // si no hay expresión, usualmente queremos que la expresión incluya el número actual
                state = state.copy(expression = state.display + opChar)
            } else {
                // reemplazar operador final si existe
                val expr = if (isLastOperatorOrOpenParen(state.expression)) {
                    // si termina en operador, reemplazar
                    if (state.expression.isNotEmpty()) state.expression.dropLast(1) + opChar else state.expression + opChar
                } else {
                    state.expression + opChar
                }
                state = state.copy(expression = expr, clearOnNext = true)
            }
            return
        }

        // commit display then operador
        val newExpr = state.expression + state.display + opChar
        state = state.copy(expression = newExpr, clearOnNext = true)
    }

    // Paréntesis: abrir
    fun onOpenParen() {
        if (state.error != null) return
        val expr = state.expression
        // Si el usuario estaba escribiendo un número distinto de "0", asumimos multiplicación implícita: 2( -> 2*(
        val newExpr = when {
            !state.clearOnNext && state.display != "0" -> expr + state.display + "*("
            expr.isEmpty() || isLastOperatorOrOpenParen(expr) -> expr + "("
            else -> expr + "*("
        }
        state = state.copy(expression = newExpr, display = "0", clearOnNext = true)
    }

    // Paréntesis: cerrar
    fun onCloseParen() {
        if (state.error != null) return
        // contar '(' sin cerrar
        val open = state.expression.count { it == '(' }
        val close = state.expression.count { it == ')' }
        if (open <= close) {
            setError("Error: paréntesis desbalanceados")
            return
        }
        val expr = if (!state.clearOnNext) {
            // si el usuario estaba escribiendo un número, lo agregamos antes de cerrar
            state.expression + state.display + ")"
        } else {
            // si estaba en clearOnNext, simplemente cerramos (o si expression termina con operador, cerramos con 0)
            if (isLastOperatorOrOpenParen(state.expression)) {
                state.expression + "0)"
            } else {
                state.expression + ")"
            }
        }
        state = state.copy(expression = expr, clearOnNext = true)
    }

    // Construye la expresión final que será evaluada al presionar '='
    fun buildFullExpression(): String {
        return when {
            state.expression.isEmpty() -> state.display
            state.expression.last().isDigit() || state.expression.last() == ')' -> state.expression
            else -> state.expression + state.display
        }
    }

    // -------------------- Parser + Evaluador (shunting-yard -> postfix eval) --------------------

    fun tokenize(input: String): List<String> {
        val tokens = mutableListOf<String>()
        var i = 0
        while (i < input.length) {
            val c = input[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || c == '.' -> {
                    var j = i
                    while (j < input.length && (input[j].isDigit() || input[j] == '.')) j++
                    tokens.add(input.substring(i, j))
                    i = j
                }
                c == '+' || c == '*' || c == '/' -> {
                    tokens.add(c.toString())
                    i++
                }
                c == '-' -> {
                    // determinar si '-' es unario (u-) o binario
                    val prev = if (tokens.isEmpty()) null else tokens.last()
                    if (prev == null || prev == "(" || prev == "+" || prev == "-" || prev == "*" || prev == "/") {
                        tokens.add("u-") // unary minus
                    } else {
                        tokens.add("-")
                    }
                    i++
                }
                c == '(' || c == ')' -> {
                    tokens.add(c.toString())
                    i++
                }
                else -> {
                    // carácter inesperado -> lo tomamos como token (esto causará error luego)
                    tokens.add(c.toString())
                    i++
                }
            }
        }
        return tokens
    }

    fun precedence(op: String): Int = when (op) {
        "u-" -> 4
        "*", "/" -> 3
        "+", "-" -> 2
        else -> 0
    }

    fun isLeftAssociative(op: String): Boolean = when (op) {
        "u-" -> false
        "*", "/", "+", "-" -> true
        else -> true
    }

    @Throws(IllegalArgumentException::class, ArithmeticException::class)
    fun toPostfix(tokens: List<String>): List<String> {
        val output = mutableListOf<String>()
        val stack = ArrayDeque<String>()
        for (t in tokens) {
            when {
                t.isEmpty() -> continue
                t[0].isDigit() || (t.length > 1 && t[0] == '.' ) -> output.add(t)
                t == "u-" || t == "+" || t == "-" || t == "*" || t == "/" -> {
                    while (stack.isNotEmpty()) {
                        val top = stack.first()
                        if (top == "(") break
                        val topPrec = precedence(top)
                        val tokPrec = precedence(t)
                        if ((isLeftAssociative(t) && tokPrec <= topPrec) || (!isLeftAssociative(t) && tokPrec < topPrec)) {
                            output.add(stack.removeFirst())
                        } else break
                    }
                    stack.addFirst(t)
                }
                t == "(" -> stack.addFirst(t)
                t == ")" -> {
                    while (stack.isNotEmpty() && stack.first() != "(") output.add(stack.removeFirst())
                    if (stack.isEmpty() || stack.first() != "(") throw IllegalArgumentException("Paréntesis desbalanceados")
                    stack.removeFirst() // quitar '('
                }
                else -> throw IllegalArgumentException("Token inválido: $t")
            }
        }
        while (stack.isNotEmpty()) {
            val top = stack.removeFirst()
            if (top == "(" || top == ")") throw IllegalArgumentException("Paréntesis desbalanceados")
            output.add(top)
        }
        return output
    }

    @Throws(IllegalArgumentException::class, ArithmeticException::class)
    fun evalPostfix(postfix: List<String>): BigDecimal {
        val stack = ArrayDeque<BigDecimal>()
        for (t in postfix) {
            when {
                t[0].isDigit() || (t.length > 1 && t[0] == '.') -> stack.addFirst(toBD(t))
                t == "u-" -> {
                    if (stack.isEmpty()) throw IllegalArgumentException("Operando faltante para u-")
                    val v = stack.removeFirst()
                    stack.addFirst(v.negate())
                }
                t == "+" || t == "-" || t == "*" || t == "/" -> {
                    if (stack.size < 2) throw IllegalArgumentException("Operando faltante para $t")
                    val b = stack.removeFirst()
                    val a = stack.removeFirst()
                    val r = when (t) {
                        "+" -> a.add(b, mc)
                        "-" -> a.subtract(b, mc)
                        "*" -> a.multiply(b, mc)
                        "/" -> {
                            if (b.compareTo(BigDecimal.ZERO) == 0) throw ArithmeticException("División por cero")
                            a.divide(b, 12, RoundingMode.HALF_UP)
                        }
                        else -> throw IllegalArgumentException("Operador desconocido: $t")
                    }
                    stack.addFirst(r)
                }
                else -> throw IllegalArgumentException("Token inválido en evaluación: $t")
            }
        }
        if (stack.size != 1) throw IllegalArgumentException("Sintaxis inválida")
        return stack.first()
    }

    fun evaluateExpression(expr: String): BigDecimal {
        val tokens = tokenize(expr)
        val postfix = toPostfix(tokens)
        return evalPostfix(postfix)
    }

    // Acción '=' -> calculamos la expresión completa
    fun onEquals() {
        if (state.error != null) return
        val fullExpr = buildFullExpression()
        try {
            val result = evaluateExpression(fullExpr)
            state = CalcState(display = fmt(result))
        } catch (ae: ArithmeticException) {
            setError("Error: división por cero")
        } catch (ie: IllegalArgumentException) {
            setError("Error: ${ie.message}")
        } catch (e: Exception) {
            setError("Error: sintaxis inválida")
        }
    }

    // -------------------- UI --------------------

    CalculatorUI(
        display = state.display,
        expression = expressionText(state),
        isError = state.error != null,
        onDigit = ::onDigit,
        onDecimal = ::onDecimal,
        onClearAll = ::onClearAll,
        onDelete = ::onDelete,
        onPercent = ::onPercent,
        onOpAdd = { onOperation('+') },
        onOpSub = { onOperation('-') },
        onOpMul = { onOperation('*') },
        onOpDiv = { onOperation('/') },
        onEquals = ::onEquals,
        onOpenParen = ::onOpenParen,
        onCloseParen = ::onCloseParen
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalculatorUI(
    display: String,
    expression: String,
    isError: Boolean,
    onDigit: (Char) -> Unit,
    onDecimal: () -> Unit,
    onClearAll: () -> Unit,
    onDelete: () -> Unit,
    onPercent: () -> Unit,
    onOpAdd: () -> Unit,
    onOpSub: () -> Unit,
    onOpMul: () -> Unit,
    onOpDiv: () -> Unit,
    onEquals: () -> Unit,
    onOpenParen: () -> Unit,
    onCloseParen: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
    ) {
        // Display
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.BottomEnd
        ) {
            Column(horizontalAlignment = Alignment.End) {
                // Expresión en construcción o mensaje de error
                TextField(
                    value = expression,
                    onValueChange = {},
                    readOnly = true,
                    textStyle = TextStyle(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.End,
                        lineHeight = 22.sp,
                        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    ),
                    // CORRECCIÓN AQUÍ
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(2.dp))
                // Número principal / resultado
                TextField(
                    value = display,
                    onValueChange = {},
                    readOnly = true,
                    textStyle = TextStyle(
                        fontSize = 48.sp,
                        fontWeight = FontWeight.Light,
                        textAlign = TextAlign.End,
                        lineHeight = 52.sp
                    ),
                    // Y CORRECCIÓN AQUÍ
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Fila extra para paréntesis
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            CalcButton("(", Modifier.weight(1f), onOpenParen)
            CalcButton(")", Modifier.weight(1f), onCloseParen)
            Spacer(modifier = Modifier.weight(1f))
            Spacer(modifier = Modifier.weight(1f))
        }

        // Teclado
        val padModifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)

        Column(
            modifier = padModifier,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CalcButton("AC", Modifier.weight(1f), onClearAll)
                CalcButton("⌫",  Modifier.weight(1f), onDelete)
                CalcButton("%",  Modifier.weight(1f), onPercent)
                CalcButton("÷",  Modifier.weight(1f), onOpDiv)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CalcButton("7", Modifier.weight(1f)) { onDigit('7') }
                CalcButton("8", Modifier.weight(1f)) { onDigit('8') }
                CalcButton("9", Modifier.weight(1f)) { onDigit('9') }
                CalcButton("×", Modifier.weight(1f), onOpMul)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CalcButton("4", Modifier.weight(1f)) { onDigit('4') }
                CalcButton("5", Modifier.weight(1f)) { onDigit('5') }
                CalcButton("6", Modifier.weight(1f)) { onDigit('6') }
                CalcButton("−", Modifier.weight(1f), onOpSub)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CalcButton("1", Modifier.weight(1f)) { onDigit('1') }
                CalcButton("2", Modifier.weight(1f)) { onDigit('2') }
                CalcButton("3", Modifier.weight(1f)) { onDigit('3') }
                CalcButton("+", Modifier.weight(1f), onOpAdd)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                // "0" ancho doble
                CalcButton("0", Modifier.weight(2f)) { onDigit('0') }
                CalcButton(".", Modifier.weight(1f), onDecimal)
                CalcButton("=", Modifier.weight(1f), onEquals)
            }
        }
    }
}

@Composable
private fun CalcButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(64.dp)
    ) {
        Text(label, fontSize = 22.sp)
    }
}
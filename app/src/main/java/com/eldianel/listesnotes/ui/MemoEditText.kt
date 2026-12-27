package com.eldianel.listesnotes.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.Spannable
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.widget.EditText
import com.eldianel.listesnotes.data.NoteContent
import com.eldianel.listesnotes.data.RichText
import com.eldianel.listesnotes.data.TextSpan
import com.eldianel.listesnotes.data.TextStyleKind

/** Distingue notre mise en forme de celle ajoutée par le clavier (soulignement des suggestions). */
private interface MemoSpan { val kind: TextStyleKind; val argb: Int? get() = null }
private class BoldSpan : StyleSpan(Typeface.BOLD), MemoSpan { override val kind = TextStyleKind.BOLD }
private class ItalicSpan : StyleSpan(Typeface.ITALIC), MemoSpan { override val kind = TextStyleKind.ITALIC }
private class UnderSpan : UnderlineSpan(), MemoSpan { override val kind = TextStyleKind.UNDERLINE }
private class StrikeSpan : StrikethroughSpan(), MemoSpan { override val kind = TextStyleKind.STRIKE }
private class ColorSpan(override val argb: Int) : ForegroundColorSpan(argb), MemoSpan { override val kind = TextStyleKind.COLOR }

fun readSpans(text: Spanned): List<TextSpan> = RichText.normalize(
    text.getSpans(0, text.length, MemoSpan::class.java)
        .map { TextSpan(text.getSpanStart(it), text.getSpanEnd(it), it.kind, it.argb) }
)

fun writeSpans(text: Spannable, spans: List<TextSpan>) {
    text.getSpans(0, text.length, MemoSpan::class.java).forEach(text::removeSpan)
    for (s in spans) {
        val start = s.start.coerceIn(0, text.length)
        val end = s.end.coerceIn(start, text.length)
        if (start == end) continue
        val span: Any = when (s.kind) {
            TextStyleKind.BOLD -> BoldSpan()
            TextStyleKind.ITALIC -> ItalicSpan()
            TextStyleKind.UNDERLINE -> UnderSpan()
            TextStyleKind.STRIKE -> StrikeSpan()
            TextStyleKind.COLOR -> ColorSpan(s.color ?: continue)
        }
        text.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}

/**
 * Champ de texte natif : curseur, sélection par appui long, poignées et copier-coller
 * se comportent comme dans les autres applications Android.
 */
@SuppressLint("ViewConstructor")
class MemoEditText(
    context: Context,
    initial: NoteContent,
    private val onChange: (String, List<TextSpan>) -> Unit,
    private val onSelection: (Int, Int) -> Unit,
) : EditText(context) {

    // Le constructeur parent appelle onSelectionChanged avant que nos champs existent.
    private var ready = false

    init {
        background = null
        gravity = Gravity.TOP or Gravity.START
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        isVerticalScrollBarEnabled = true
        setText(initial.text, BufferType.EDITABLE)
        writeSpans(text, initial.spans)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable) = changed()
        })
        ready = true
    }

    fun toggle(kind: TextStyleKind) = restyle { spans, a, b -> RichText.toggle(spans, a, b, kind) }
    fun color(argb: Int?) = restyle { spans, a, b -> RichText.setColor(spans, a, b, argb) }

    private fun restyle(change: (List<TextSpan>, Int, Int) -> List<TextSpan>) {
        val a = minOf(selectionStart, selectionEnd)
        val b = maxOf(selectionStart, selectionEnd)
        if (a < 0 || a == b) return
        writeSpans(text, change(readSpans(text), a, b))
        changed()
    }

    private fun changed() = onChange(text.toString(), readSpans(text))

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        if (ready) onSelection(minOf(selStart, selEnd), maxOf(selStart, selEnd))
    }

    /** Colle le texte seul, sans la mise en forme de l'autre application. */
    override fun onTextContextMenuItem(id: Int): Boolean =
        super.onTextContextMenuItem(if (id == android.R.id.paste) android.R.id.pasteAsPlainText else id)
}

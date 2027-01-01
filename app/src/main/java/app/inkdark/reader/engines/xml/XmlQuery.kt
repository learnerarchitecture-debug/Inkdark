package app.inkdark.reader.engines.xml

/** One element (or attribute) matched by an [XmlQuery]. */
data class XmlQueryMatch(
    val path: String,
    val element: XmlContent.El,
    /** "element" for element matches, "attribute" for matches produced by `//@attr`. */
    val context: String,
)

/** Result of [XmlQuery.query]; [error] is non-null when the expression could not be parsed. */
data class XmlQueryResult(
    val matches: List<XmlQueryMatch>,
    val error: String?,
    val truncated: Boolean,
)

/**
 * A pragmatic XPath subset for the XML viewer's find bar:
 *
 * - `//tag` every element with that tag, anywhere (the root itself included)
 * - `/root/child` absolute chain starting at the document root
 * - `.//tag` relative descent (equivalent to `//tag` when run against a root)
 * - `//tag[@attr]`, `//tag[@attr='value']`, `//tag[@attr="value"]`
 * - `//tag[text()='value']` compared against the concatenated direct text children
 * - `//tag[contains(@attr,'value')]`
 * - `//@attr` selects attributes of matching elements (match context = "attribute")
 *
 * Positional predicates (`[1]`), axes, namespaces and other functions are rejected with a
 * clear error. Results are capped at [MAX_MATCHES]; beyond that [XmlQueryResult.truncated]
 * is true.
 */
object XmlQuery {

    const val MAX_MATCHES = 5000

    /** Safety valve for pathological documents: stops after this many visited elements. */
    private const val MAX_VISITED = 100_000

    fun query(root: XmlContent.El, expression: String): XmlQueryResult {
        val plan: Plan = try {
            parse(expression)
        } catch (e: XmlQuerySyntaxException) {
            return XmlQueryResult(emptyList(), e.message, false)
        }

        if (plan is AttrPlan) {
            val matches = ArrayList<XmlQueryMatch>()
            val all = ArrayList<XmlQueryMatch>()
            // The whole-document walk is bounded by MAX_VISITED like every other path, so a
            // huge document can't blow up memory before the match cap is ever reached.
            val walkCut = collectAll("/" + root.tag, root, all)
            for (match in all) {
                for ((name, _) in match.element.attrs) {
                    if (name == plan.name) {
                        matches.add(XmlQueryMatch("${match.path}/@$name", match.element, "attribute"))
                        if (matches.size >= MAX_MATCHES) {
                            return XmlQueryResult(matches, null, true)
                        }
                    }
                }
            }
            return XmlQueryResult(matches, null, walkCut)
        }

        val steps = (plan as StepsPlan).steps
        var current: List<XmlQueryMatch> = listOf(XmlQueryMatch("/" + root.tag, root, "element"))
        var visited = 0

        for ((stepIndex, step) in steps.withIndex()) {
            val next = ArrayList<XmlQueryMatch>()
            var hitLimit = false
            if (step.recursive) {
                for (match in current) {
                    // A top-level //tag also considers the root element itself, like XPath.
                    val includeSelf = stepIndex == 0
                    if (includeSelf && step.tagMatches(match.element.tag) && step.predicatesOk(match.element)) {
                        next.add(match)
                        if (next.size >= MAX_MATCHES) {
                            hitLimit = true
                            break
                        }
                    }
                    val stop = collectDescendants(match.path, match.element, step, next)
                    visited++
                    if (stop || visited > MAX_VISITED) {
                        hitLimit = stop
                        if (visited > MAX_VISITED) hitLimit = true
                        break
                    }
                }
            } else {
                for (match in current) {
                    visited++
                    if (visited > MAX_VISITED) {
                        hitLimit = true
                        break
                    }
                    if (stepIndex == 0 && steps.first().absoluteRoot) {
                        // Absolute /root/... : the first segment is matched against the root.
                        if (step.tagMatches(match.element.tag) && step.predicatesOk(match.element)) {
                            next.add(match)
                            if (next.size >= MAX_MATCHES) {
                                hitLimit = true
                                break
                            }
                        }
                        continue
                    }
                    val children = match.element.children.filterIsInstance<XmlContent.El>()
                    val totals = HashMap<String, Int>()
                    for (child in children) totals[child.tag] = (totals[child.tag] ?: 0) + 1
                    val grouped = HashMap<String, Int>()
                    for (child in children) {
                        if (!step.tagMatches(child.tag) || !step.predicatesOk(child)) continue
                        val occurrence = (grouped[child.tag] ?: 0) + 1
                        grouped[child.tag] = occurrence
                        val total = totals[child.tag] ?: 1
                        val suffix = if (total > 1) "[$occurrence]" else ""
                        next.add(XmlQueryMatch(match.path + "/" + child.tag + suffix, child, "element"))
                        if (next.size >= MAX_MATCHES) {
                            hitLimit = true
                            break
                        }
                    }
                }
            }
            if (hitLimit) {
                // The query result is the final step's output; keep what was collected, capped.
                val capped = if (next.size > MAX_MATCHES) next.subList(0, MAX_MATCHES) else next
                return XmlQueryResult(capped, null, true)
            }
            current = next
            if (current.isEmpty()) break
        }

        return XmlQueryResult(current, null, false)
    }

    /**
     * Appends every descendant of [el] whose path-position matches [step] to [out].
     * Returns true when the output reached the match cap.
     */
    private fun collectDescendants(
        parentPath: String,
        el: XmlContent.El,
        step: Step,
        out: MutableList<XmlQueryMatch>,
    ): Boolean {
        val children = el.children.filterIsInstance<XmlContent.El>()
        // Tag totals are precomputed once per element; counting per child was O(children²).
        val totals = HashMap<String, Int>()
        for (child in children) totals[child.tag] = (totals[child.tag] ?: 0) + 1
        val grouped = HashMap<String, Int>()
        for (child in children) {
            val total = totals[child.tag] ?: 1
            val occurrence = (grouped[child.tag] ?: 0) + 1
            grouped[child.tag] = occurrence
            val suffix = if (total > 1) "[$occurrence]" else ""
            val childPath = parentPath + "/" + child.tag + suffix
            if (step.tagMatches(child.tag) && step.predicatesOk(child)) {
                out.add(XmlQueryMatch(childPath, child, "element"))
                if (out.size >= MAX_MATCHES) return true
            }
            if (collectDescendants(childPath, child, step, out)) return true
        }
        return false
    }

    /**
     * Collects every element with its full path (used by //@attr). Returns true when the
     * MAX_VISITED safety valve stopped the walk, so the caller can report truncation.
     */
    private fun collectAll(path: String, el: XmlContent.El, out: MutableList<XmlQueryMatch>): Boolean {
        if (out.size >= MAX_VISITED) return true
        out.add(XmlQueryMatch(path, el, "element"))
        val children = el.children.filterIsInstance<XmlContent.El>()
        val totals = HashMap<String, Int>()
        for (child in children) totals[child.tag] = (totals[child.tag] ?: 0) + 1
        val grouped = HashMap<String, Int>()
        for (child in children) {
            val total = totals[child.tag] ?: 1
            val occurrence = (grouped[child.tag] ?: 0) + 1
            grouped[child.tag] = occurrence
            val suffix = if (total > 1) "[$occurrence]" else ""
            if (collectAll(path + "/" + child.tag + suffix, child, out)) return true
        }
        return false
    }

    // ---- parsing ----

    private class XmlQuerySyntaxException(message: String) : Exception(message)

    private sealed interface Plan

    /** `//@attr` selects attributes. */
    private class AttrPlan(val name: String) : Plan

    /** One or more element steps. */
    private class StepsPlan(val steps: List<Step>) : Plan

    private class Step(
        val tag: String,
        val recursive: Boolean,
        val absoluteRoot: Boolean,
        val predicates: List<Predicate>,
    ) {
        fun tagMatches(tag: String): Boolean = this.tag == "*" || this.tag == tag

        fun predicatesOk(el: XmlContent.El): Boolean = predicates.all { it.matches(el) }
    }

    private sealed interface Predicate {
        fun matches(el: XmlContent.El): Boolean
    }

    private class HasAttr(val name: String) : Predicate {
        override fun matches(el: XmlContent.El) = el.attrs.any { it.first == name }
    }

    private class AttrEquals(val name: String, val value: String) : Predicate {
        override fun matches(el: XmlContent.El) = el.attrs.any { it.first == name && it.second == value }
    }

    private class AttrContains(val name: String, val value: String) : Predicate {
        override fun matches(el: XmlContent.El) =
            el.attrs.any { it.first == name && it.second.contains(value) }
    }

    private class TextEquals(val value: String) : Predicate {
        override fun matches(el: XmlContent.El) =
            el.children.filterIsInstance<XmlContent.Txt>().joinToString("") { it.value } == value
    }

    private fun parse(expression: String): Plan {
        val expr = expression.trim()
        if (expr.isEmpty()) throw XmlQuerySyntaxException("Empty query")

        var i = 0
        var recursive = false
        var absoluteRoot = false
        when {
            expr.startsWith(".//") -> {
                recursive = true
                i = 3
            }
            expr.startsWith("//") -> {
                recursive = true
                i = 2
            }
            expr.startsWith("/") -> {
                absoluteRoot = true
                i = 1
            }
            else -> {
                // Bare "tag" is accepted as a shorthand for //tag.
                recursive = true
            }
        }

        // //@attr: attribute selection over the whole document.
        if (i < expr.length && expr[i] == '@') {
            val name = readAttrName(expr, i + 1)
            if (i + 1 + name.length != expr.length) {
                throw XmlQuerySyntaxException("Unsupported query '$expr' after '@$name'")
            }
            return AttrPlan(name)
        }

        val steps = ArrayList<Step>()
        if (absoluteRoot) {
            val parts = splitPath(expr, i)
            if (parts.isEmpty()) throw XmlQuerySyntaxException("Query '$expr' did not select anything")
            for (part in parts) {
                steps.add(parseStep(part, recursive = false, absoluteRoot = false))
            }
            steps[0] = steps[0].copyAbsolute(true)
        } else {
            if (expr.indexOf('/', i) >= 0) {
                throw XmlQuerySyntaxException(
                    "Unsupported: recursive queries cannot be combined with further path steps " +
                        "in '$expr'"
                )
            }
            steps.add(parseStep(expr.substring(i), recursive = true, absoluteRoot = false))
        }
        return StepsPlan(steps)
    }

    private fun Step.copyAbsolute(absolute: Boolean): Step =
        Step(tag, recursive, absolute, predicates)

    private fun parseStep(text: String, recursive: Boolean, absoluteRoot: Boolean): Step {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) throw XmlQuerySyntaxException("Empty path segment")
        if (trimmed.startsWith("@")) {
            throw XmlQuerySyntaxException("Attribute selection is only supported as '//@attr'")
        }
        val open = trimmed.indexOf('[')
        val tag: String
        val predicates = ArrayList<Predicate>()
        if (open < 0) {
            tag = trimmed
        } else {
            if (!trimmed.endsWith("]")) throw XmlQuerySyntaxException("Unclosed '[' in '$trimmed'")
            tag = trimmed.substring(0, open)
            val close = matchingBracket(trimmed, open)
            if (close != trimmed.length - 1) {
                throw XmlQuerySyntaxException(
                    "Unsupported predicate combination in '[$trimmed]' (one predicate per step)"
                )
            }
            val body = trimmed.substring(open + 1, close).trim()
            predicates.add(parsePredicate(body))
        }
        if (tag.isEmpty()) throw XmlQuerySyntaxException("Expected a tag name in '$trimmed'")
        if (tag.contains('/') || tag.contains(' ') || tag.contains('@')) {
            throw XmlQuerySyntaxException("Unsupported tag expression '$tag'")
        }
        return Step(tag, recursive, absoluteRoot, predicates)
    }

    private fun parsePredicate(body: String): Predicate {
        if (body.isEmpty()) throw XmlQuerySyntaxException("Empty predicate '[]'")
        if (body.startsWith("@")) {
            val eq = findTopLevelEquals(body)
            if (eq < 0) {
                val name = readAttrName(body, 1)
                if (body.substring(1 + name.length).isNotBlank()) {
                    throw XmlQuerySyntaxException("Unsupported predicate '[$body]'")
                }
                return HasAttr(name)
            }
            val name = readAttrName(body, 1, eq)
            val value = parseQuoted(body.substring(eq + 1).trim())
            return AttrEquals(name, value)
        }
        if (body.startsWith("text()")) {
            val eq = findTopLevelEquals(body)
            if (eq < 0) throw XmlQuerySyntaxException("Unsupported predicate 'text()' without comparison")
            val value = parseQuoted(body.substring(eq + 1).trim())
            return TextEquals(value)
        }
        val contains = CONTAINS_RE.matchEntire(body)
        if (contains != null) {
            return AttrContains(contains.groupValues[1], parseQuoted(contains.groupValues[2]))
        }
        throw XmlQuerySyntaxException(
            "Unsupported predicate '[$body]' (supported: [@attr], [@attr='value'], " +
                "[text()='value'], [contains(@attr,'value')])"
        )
    }

    private fun readAttrName(s: String, from: Int, until: Int = s.length): String {
        val sb = StringBuilder()
        var i = from
        while (i < until && (s[i].isLetterOrDigit() || s[i] == '_' || s[i] == '-' || s[i] == ':')) {
            sb.append(s[i])
            i++
        }
        if (sb.isEmpty()) throw XmlQuerySyntaxException("Expected an attribute name")
        return sb.toString()
    }

    private fun parseQuoted(s: String): String {
        val trimmed = s.trim()
        if (trimmed.length < 2) throw XmlQuerySyntaxException("Expected a quoted value")
        val quote = trimmed[0]
        if (quote != '\'' && quote != '"') throw XmlQuerySyntaxException("Expected a quoted value")
        if (trimmed.last() != quote) throw XmlQuerySyntaxException("Unterminated quoted value")
        return trimmed.substring(1, trimmed.length - 1)
    }

    private fun findTopLevelEquals(s: String): Int {
        var quote = '\u0000'
        for (i in s.indices) {
            val c = s[i]
            when {
                quote != '\u0000' -> if (c == quote) quote = '\u0000'
                c == '\'' || c == '"' -> quote = c
                c == '=' -> return i
            }
        }
        return -1
    }

    private fun matchingBracket(s: String, from: Int): Int {
        var depth = 0
        var quote = '\u0000'
        var i = from
        while (i < s.length) {
            val c = s[i]
            when {
                quote != '\u0000' -> if (c == quote) quote = '\u0000'
                c == '\'' || c == '"' -> quote = c
                c == '(' || c == '[' -> depth++
                c == ')' || c == ']' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        throw XmlQuerySyntaxException("Unclosed predicate bracket")
    }

    /** Splits "a/b[c='d']/e" (already past the leading slash) into segments. */
    private fun splitPath(s: String, from: Int): List<String> {
        val parts = ArrayList<String>()
        val sb = StringBuilder()
        var quote = '\u0000'
        var bracketDepth = 0
        var i = from
        while (i < s.length) {
            val c = s[i]
            when {
                quote != '\u0000' -> {
                    sb.append(c)
                    if (c == quote) quote = '\u0000'
                }
                c == '\'' || c == '"' -> {
                    quote = c
                    sb.append(c)
                }
                c == '[' -> {
                    bracketDepth++
                    sb.append(c)
                }
                c == ']' -> {
                    bracketDepth--
                    sb.append(c)
                }
                c == '/' && bracketDepth == 0 -> {
                    parts.add(sb.toString())
                    sb.setLength(0)
                }
                else -> sb.append(c)
            }
            i++
        }
        parts.add(sb.toString())
        return parts.filter { it.isNotBlank() }
    }

    private val CONTAINS_RE =
        Regex("^contains\\(\\s*@([\\w:-]+)\\s*,\\s*('([^']*)'|\"([^\"]*)\")\\s*\\)$")
}
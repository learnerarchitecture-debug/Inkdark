package app.inkdark.reader.engines.code

/**
 * Every code/config language InkDark can highlight.
 * Rendering itself lives in CodeHighlighter; this file is the single registry used by
 * format resolution, badges and auto profiles.
 */
data class CodeLanguage(
    val name: String,
    val badge: String,
    val extensions: List<String>,
    val filenames: List<String> = emptyList(),
    val keywords: Set<String> = emptySet(),
    val lineComments: List<String> = listOf("//"),
    val blockComment: Pair<String, String>? = "/*" to "*/",
    val stringQuotes: String = "\"'",
    val caseInsensitive: Boolean = false,
)

private fun kw(s: String): Set<String> = s.split(' ').filter { it.isNotBlank() }.toSet()

object CodeLanguages {

    private val KOTLIN = CodeLanguage(
        name = "Kotlin", badge = "KT", extensions = listOf("kt", "kts"),
        keywords = kw(
            "package import class interface object fun val var if else when for while do return break continue " +
                "try catch finally throw is as in out by constructor init this super null true false typeof " +
                "data sealed enum open override private public protected internal abstract companion suspend " +
                "inline noinline crossinline lateinit const operator infix tailrec vararg reified annotation " +
                "typealias where get set actual expect"
        ),
    )
    private val JAVA = CodeLanguage(
        name = "Java", badge = "JV", extensions = listOf("java"),
        keywords = kw(
            "package import class interface enum extends implements public private protected static final " +
                "abstract synchronized volatile transient native if else for while do switch case default " +
                "break continue return try catch finally throw throws new this super null true false " +
                "instanceof void int long double float boolean char byte short var record sealed permits yield"
        ),
    )
    private val PYTHON = CodeLanguage(
        name = "Python", badge = "PY", extensions = listOf("py", "pyw", "pyi"),
        lineComments = listOf("#"), blockComment = null, stringQuotes = "\"'",
        keywords = kw(
            "def class return if elif else for while in not and or is None True False import from as with " +
                "try except finally raise pass break continue lambda global nonlocal yield assert del async " +
                "await match case self cls"
        ),
    )
    private val JAVASCRIPT = CodeLanguage(
        name = "JavaScript", badge = "JS", extensions = listOf("js", "mjs", "cjs", "jsx"),
        stringQuotes = "\"'`",
        keywords = kw(
            "function const let var if else for while do switch case default break continue return try catch " +
                "finally throw new this class extends super import export from as async await yield typeof " +
                "instanceof in of delete void null undefined true false static get set debugger with"
        ),
    )
    private val TYPESCRIPT = CodeLanguage(
        name = "TypeScript", badge = "TS", extensions = listOf("ts", "tsx"),
        stringQuotes = "\"'`",
        keywords = kw(
            "function const let var if else for while do switch case default break continue return try catch " +
                "finally throw new this class extends super import export from as async await yield typeof " +
                "instanceof in of delete void null undefined true false static get set debugger interface type " +
                "enum implements public private protected readonly abstract declare namespace module keyof infer " +
                "is satisfies any unknown never string number boolean object symbol bigint"
        ),
    )
    private val C = CodeLanguage(
        name = "C", badge = "C", extensions = listOf("c", "h"),
        keywords = kw(
            "auto break case char const continue default do double else enum extern float for goto if inline " +
                "int long register restrict return short signed sizeof static struct switch typedef union " +
                "unsigned void volatile while NULL true false"
        ),
    )
    private val CPP = CodeLanguage(
        name = "C++", badge = "C+", extensions = listOf("cpp", "cc", "cxx", "hpp", "hh", "hxx"),
        keywords = kw(
            "alignas auto bool break case catch char class const constexpr continue decltype default delete do " +
                "double else enum explicit export extern false float for friend goto if inline int long mutable " +
                "namespace new noexcept nullptr operator private protected public register reinterpret_cast " +
                "return short signed sizeof static static_cast struct switch template this throw true try " +
                "typedef typename union unsigned using virtual void volatile while override final concept " +
                "requires co_await co_return co_yield"
        ),
    )
    private val CSHARP = CodeLanguage(
        name = "C#", badge = "C#", extensions = listOf("cs"),
        keywords = kw(
            "using namespace class struct interface enum record public private protected internal static readonly " +
                "const abstract virtual override sealed partial async await if else for foreach while do switch " +
                "case default break continue return try catch finally throw new this base null true false var " +
                "void int long double float bool string decimal char byte short object out ref in params get set " +
                "yield lock nameof is as typeof where"
        ),
    )
    private val GO = CodeLanguage(
        name = "Go", badge = "GO", extensions = listOf("go"),
        stringQuotes = "\"'`",
        keywords = kw(
            "package import func var const type struct interface map chan go defer if else for range switch " +
                "case default break continue fallthrough return goto select nil true false iota make new len " +
                "cap append copy delete panic recover"
        ),
    )
    private val RUST = CodeLanguage(
        name = "Rust", badge = "RS", extensions = listOf("rs"),
        keywords = kw(
            "as async await break const continue crate dyn else enum extern false fn for if impl in let loop " +
                "match mod move mut pub ref return self Self static struct super trait true type unsafe use " +
                "where while union macro_rules"
        ),
    )
    private val RUBY = CodeLanguage(
        name = "Ruby", badge = "RB", extensions = listOf("rb", "rake", "gemspec"),
        lineComments = listOf("#"), blockComment = null,
        keywords = kw(
            "def end class module if elsif else unless while until for in do begin rescue ensure raise return " +
                "yield break next redo retry self nil true false and or not then case when lambda proc require " +
                "require_relative attr_accessor attr_reader attr_writer alias super"
        ),
    )
    private val PHP = CodeLanguage(
        name = "PHP", badge = "PHP", extensions = listOf("php"),
        lineComments = listOf("//", "#"),
        keywords = kw(
            "function class interface trait extends implements public private protected static final abstract " +
                "const use namespace if else elseif for foreach while do switch case default break continue " +
                "return try catch finally throw new clone echo print require require_once include include_once " +
                "isset unset empty array list match fn true false null as and or xor global"
        ),
    )
    private val SWIFT = CodeLanguage(
        name = "Swift", badge = "SW", extensions = listOf("swift"),
        keywords = kw(
            "import class struct enum protocol extension func init deinit var let if else guard switch case " +
                "default for while repeat return break continue fallthrough throw throws try catch do defer " +
                "public private fileprivate internal open static final override mutating nonmutating lazy weak " +
                "unowned self Self super nil true false async await actor some any where in is as typealias " +
                "associatedtype subscript convenience required dynamic"
        ),
    )
    private val DART = CodeLanguage(
        name = "Dart", badge = "DT", extensions = listOf("dart"),
        keywords = kw(
            "import library part class extends implements with mixin abstract final const var late static " +
                "required factory get set if else for while do switch case default break continue return try " +
                "catch finally throw rethrow new this super null true false void int double num String bool " +
                "List Map Set Future Stream async await yield sync enum sealed operator covariant"
        ),
    )
    private val LUA = CodeLanguage(
        name = "Lua", badge = "LUA", extensions = listOf("lua"),
        lineComments = listOf("--"), blockComment = null,
        keywords = kw(
            "and break do else elseif end false for function goto if in local nil not or repeat return then " +
                "true until while self"
        ),
    )
    private val R = CodeLanguage(
        name = "R", badge = "R", extensions = listOf("r"),
        lineComments = listOf("#"), blockComment = null,
        keywords = kw(
            "function if else for while repeat break next return in library require TRUE FALSE NULL NA NaN " +
                "Inf true false null"
        ),
    )
    private val SHELL = CodeLanguage(
        name = "Shell", badge = "SH", extensions = listOf("sh", "bash", "zsh"),
        lineComments = listOf("#"), blockComment = null,
        keywords = kw(
            "if then else elif fi for while until do done case esac function return exit in local export " +
                "readonly unset shift source alias echo read set trap select time true false"
        ),
    )
    private val POWERSHELL = CodeLanguage(
        name = "PowerShell", badge = "PS", extensions = listOf("ps1", "psm1", "psd1"),
        lineComments = listOf("#"), blockComment = ("<#" to "#>"), caseInsensitive = true,
        keywords = kw(
            "function param begin process end if elseif else switch foreach for while do until break continue " +
                "return try catch finally throw trap class enum using namespace filter in true false null " +
                "where foreach write-host"
        ),
    )
    private val SQL = CodeLanguage(
        name = "SQL", badge = "SQL", extensions = listOf("sql"),
        lineComments = listOf("--"), blockComment = ("/*" to "*/"), caseInsensitive = true,
        keywords = kw(
            "select from where insert into values update set delete create table alter drop index view join " +
                "inner left right outer full on group by order having limit offset distinct union all as and " +
                "or not null is in like between exists case when then else end primary key foreign references " +
                "default unique constraint begin commit rollback transaction with returning"
        ),
    )
    private val CSS = CodeLanguage(
        name = "CSS", badge = "CSS", extensions = listOf("css", "scss", "sass", "less"),
        keywords = kw(
            "important media import keyframes supports font-face inherit initial unset none auto block flex " +
                "grid inline absolute relative fixed sticky hidden visible solid dashed transparent"
        ),
    )
    private val GROOVY = CodeLanguage(
        name = "Groovy", badge = "GRV", extensions = listOf("groovy", "gradle"),
        keywords = kw(
            "def class interface extends implements import package if else for while switch case default break " +
                "continue return try catch finally throw new this super null true false static final public " +
                "private protected abstract void int long double boolean String var val"
        ),
    )
    private val SCALA = CodeLanguage(
        name = "Scala", badge = "SC", extensions = listOf("scala", "sc"),
        keywords = kw(
            "package import class object trait extends with def val var if else for while do match case return " +
                "new this super null true false try catch finally throw sealed abstract final implicit lazy " +
                "override private protected override type yield some none"
        ),
    )
    private val ELIXIR = CodeLanguage(
        name = "Elixir", badge = "EX", extensions = listOf("ex", "exs"),
        lineComments = listOf("#"), blockComment = null,
        keywords = kw(
            "def defp defmodule defmacro defstruct do end if else unless case cond with fn for receive after " +
                "raise rescue try catch import alias require use true false nil and or not in when"
        ),
    )
    private val ERLANG = CodeLanguage(
        name = "Erlang", badge = "ERL", extensions = listOf("erl", "hrl"),
        lineComments = listOf("%"), blockComment = null,
        keywords = kw(
            "module export import record define if case of end fun receive after try catch throw begin when " +
                "andalso orelse true false"
        ),
    )
    private val HASKELL = CodeLanguage(
        name = "Haskell", badge = "HS", extensions = listOf("hs"),
        lineComments = listOf("--"), blockComment = ("{-" to "-}"),
        keywords = kw(
            "module import where data type newtype class instance deriving do let in if then else case of " +
                "infix infixl infixr default foreign forall family"
        ),
    )
    private val ZIG = CodeLanguage(
        name = "Zig", badge = "ZIG", extensions = listOf("zig"),
        keywords = kw(
            "const var fn struct enum union if else while for switch case break continue return defer errdefer " +
                "try catch orelse null true false pub export extern inline comptime usingnamespace and or"
        ),
    )
    private val BATCH = CodeLanguage(
        name = "Batch", badge = "BAT", extensions = listOf("bat", "cmd"),
        lineComments = listOf("::", "rem "), blockComment = null, caseInsensitive = true,
        keywords = kw(
            "echo set if else goto call exit for in do not exist defined errorlevel pause shift setlocal " +
                "endlocal enabledelayedexpansion start copy del ren mkdir rmdir cd pushd popd"
        ),
    )
    private val DOCKER = CodeLanguage(
        name = "Dockerfile", badge = "DKR", extensions = listOf("dockerfile"),
        filenames = listOf("dockerfile", "containerfile"),
        lineComments = listOf("#"), blockComment = null, caseInsensitive = true,
        keywords = kw(
            "from run cmd label maintainer expose env add copy entrypoint volume user workdir arg onbuild " +
                "stopsignal healthcheck shell as"
        ),
    )
    private val MAKE = CodeLanguage(
        name = "Makefile", badge = "MK", extensions = listOf("mk", "mak"),
        filenames = listOf("makefile", "gnumakefile"),
        lineComments = listOf("#"), blockComment = null,
        keywords = kw(
            "ifeq ifneq ifdef ifndef else endif include define endef override export unexport .PHONY"
        ),
    )
    private val YAML = CodeLanguage(
        name = "YAML", badge = "YML", extensions = listOf("yaml", "yml"),
        lineComments = listOf("#"), blockComment = null,
        keywords = kw("true false null yes no on off"),
    )
    private val TOML = CodeLanguage(
        name = "TOML", badge = "TML", extensions = listOf("toml"),
        lineComments = listOf("#"), blockComment = null,
        keywords = kw("true false"),
    )
    private val JSON_LANG = CodeLanguage(
        name = "JSON", badge = "{}", extensions = listOf("json"),
        blockComment = null, keywords = kw("true false null"),
    )
    private val HTML_LANG = CodeLanguage(
        name = "HTML", badge = "<>", extensions = listOf("html", "htm", "xhtml", "vue", "svelte"),
        blockComment = null, keywords = emptySet(),
    )
    private val XML_LANG = CodeLanguage(
        name = "XML", badge = "</>", extensions = listOf("xml", "xsd", "xsl", "xslt", "xaml", "plist", "svg", "rss", "atom", "opml"),
        blockComment = null, keywords = emptySet(),
    )

    val all: List<CodeLanguage> = listOf(
        KOTLIN, JAVA, PYTHON, JAVASCRIPT, TYPESCRIPT, C, CPP, CSHARP, GO, RUST, RUBY, PHP, SWIFT, DART,
        LUA, R, SHELL, POWERSHELL, SQL, CSS, GROOVY, SCALA, ELIXIR, ERLANG, HASKELL, ZIG, BATCH, DOCKER,
        MAKE, YAML, TOML, HTML_LANG, XML_LANG, JSON_LANG,
    )

    val byExt: Map<String, CodeLanguage> = buildMap {
        for (lang in all) for (ext in lang.extensions) put(ext, lang)
    }

    val byFilename: Map<String, CodeLanguage> = buildMap {
        for (lang in all) for (name in lang.filenames) put(name, lang)
    }

    val byName: Map<String, CodeLanguage> = all.associateBy { it.name }

    fun forName(name: String?): CodeLanguage? = if (name == null) null else byName[name]
}

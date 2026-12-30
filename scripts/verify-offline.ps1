<#
.SYNOPSIS
    InkDark privacy & network gate.

.DESCRIPTION
    InkDark reads documents entirely on-device. The only network capability is the built-in
    updater, which may contact an allowlisted set of HTTPS release hosts. This gate enforces
    that boundary in source, dependencies, manifests and built APKs:

      1. Source scan - no network APIs or network SDKs anywhere except
         app/src/main/java/app/inkdark/reader/update/UpdateClient.kt; no WebView escapes.
      2. Update client allowlist - every URL literal is HTTPS on an allowlisted release host;
         redirects are followed manually and validated; downloads are size-capped.
      3. Update verification - SHA-256 digest, package name/version and signing certificate
         checks are wired before the system installer is opened.
      4. Gradle scan - no third-party network, analytics or ad libraries.
      5. Source manifest - declares exactly four permissions: INTERNET and
         REQUEST_INSTALL_PACKAGES for signed updates, READ_EXTERNAL_STORAGE (maxSdkVersion 29)
         for optional one-time read-only access on Android 8-10, and MANAGE_EXTERNAL_STORAGE
         for optional one-time read-only access on Android 11+; backup and cleartext traffic
         are disabled.
      6. Merged manifests - permissions are restricted to that set, the two normal biometric
         permissions and androidx.core's self-defined signature permission; storage
         permissions stay read-only and scoped.
      7. Built APKs - `aapt2 dump permissions` must match the same allowlist.

    The file name is kept from v1.0 for continuity; the gate now protects the
    "reading stays offline, network only for signed updates" boundary.

    Works on Windows PowerShell 5.1+ and PowerShell 7+ (Windows / Linux / macOS).

.EXAMPLE
    ./scripts/verify-offline.ps1
#>
param(
    [string]$Apk = '',
    [switch]$SkipApk
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
$androidNs = 'http://schemas.android.com/apk/res/android'

$script:Failures = New-Object 'System.Collections.Generic.List[string]'
$script:Passed = 0

function Write-Pass([string]$Message) {
    $script:Passed++
    Write-Host "  [ok]   $Message" -ForegroundColor Green
}

function Write-Fail([string]$Message) {
    $script:Failures.Add($Message) | Out-Null
    Write-Host "  [FAIL] $Message" -ForegroundColor Red
}

function Write-Info([string]$Message) {
    Write-Host "  [info] $Message" -ForegroundColor DarkGray
}

function Write-Section([string]$Title) {
    Write-Host ''
    Write-Host "== $Title ==" -ForegroundColor Cyan
}

# Permissions allowed in the merged manifest / APK.
# INTERNET + REQUEST_INSTALL_PACKAGES are declared by InkDark solely for signed updates.
# READ_EXTERNAL_STORAGE (Android 8-10 only, maxSdkVersion 29) and MANAGE_EXTERNAL_STORAGE
# (Android 11+, "All files access") are optional, requested at most once for read-only
# document access; the system file picker works without either.
# USE_BIOMETRIC and USE_FINGERPRINT are normal permissions merged by androidx.biometric for
# BiometricPrompt. Nothing else (write storage, media libraries, location, camera, contacts,
# notifications, overlay, advertising id, etc.) is allowed.
$AllowedPermissions = @(
    'android.permission.INTERNET',
    'android.permission.REQUEST_INSTALL_PACKAGES',
    'android.permission.READ_EXTERNAL_STORAGE',
    'android.permission.MANAGE_EXTERNAL_STORAGE',
    'android.permission.USE_BIOMETRIC',
    'android.permission.USE_FINGERPRINT'
)
$RequiredUpdatePermissions = @(
    'android.permission.INTERNET',
    'android.permission.REQUEST_INSTALL_PACKAGES'
)
$RequiredStoragePermissions = @(
    'android.permission.READ_EXTERNAL_STORAGE',
    'android.permission.MANAGE_EXTERNAL_STORAGE'
)
$RequiredSourcePermissions = @(
    'android.permission.INTERNET',
    'android.permission.REQUEST_INSTALL_PACKAGES',
    'android.permission.READ_EXTERNAL_STORAGE',
    'android.permission.MANAGE_EXTERNAL_STORAGE'
)
$AllowedSelfPermissionSuffix = '.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'

# Hosts the updater may ever contact. Must match UpdateClient.ALLOWED_HOSTS exactly.
$AllowedUpdateHosts = @(
    'api.github.com',
    'github.com',
    'objects.githubusercontent.com',
    'release-assets.githubusercontent.com'
)

# Anything matching these is rejected outright with a specific reason.
$ForbiddenPermissions = @(
    'android.permission.ACCESS_NETWORK_STATE',
    'android.permission.ACCESS_WIFI_STATE',
    'android.permission.CHANGE_NETWORK_STATE',
    'android.permission.WRITE_EXTERNAL_STORAGE',
    'android.permission.READ_MEDIA_IMAGES',
    'android.permission.READ_MEDIA_VIDEO',
    'android.permission.READ_MEDIA_AUDIO',
    'android.permission.CAMERA',
    'android.permission.RECORD_AUDIO',
    'android.permission.ACCESS_FINE_LOCATION',
    'android.permission.ACCESS_COARSE_LOCATION',
    'android.permission.READ_CONTACTS',
    'android.permission.READ_PHONE_STATE',
    'android.permission.POST_NOTIFICATIONS',
    'android.permission.SYSTEM_ALERT_WINDOW',
    'android.permission.QUERY_ALL_PACKAGES',
    'com.android.vending.BILLING'
)

function Test-PermissionAllowed([string]$Name, [string]$PackageName) {
    if ($ForbiddenPermissions -contains $Name) { return $false }
    if ($AllowedPermissions -contains $Name) { return $true }
    # androidx.core defines a signature-level self permission for registerReceiver().
    if (-not [string]::IsNullOrEmpty($PackageName) -and $Name -eq ($PackageName + $AllowedSelfPermissionSuffix)) { return $true }
    if ($Name -like '*.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION') { return $true }
    return $false
}

# ---------------------------------------------------------------------------------------
# 1. Source scan
# ---------------------------------------------------------------------------------------
Write-Section '1. Source scan (network APIs confined to the updater, WebView escapes, SDKs)'

$javaRoot = Join-Path $repoRoot 'app/src/main/java'
$sourceFiles = @(Get-ChildItem -Path $javaRoot -Recurse -File -Include *.kt, *.java -ErrorAction SilentlyContinue)
$updateClientPath = Join-Path $javaRoot 'app/inkdark/reader/update/UpdateClient.kt'
$updateClientFull = [System.IO.Path]::GetFullPath($updateClientPath)
$updateManagerPath = Join-Path $javaRoot 'app/inkdark/reader/update/UpdateManager.kt'

if ($sourceFiles.Count -eq 0) {
    Write-Fail "No Kotlin/Java sources found under $javaRoot"
} else {
    # Rules enforced in every source file, including the updater.
    $universalRules = @(
        @{ Label = 'raw Socket construction';            Pattern = '\bnew\s+Socket\s*\(' },
        @{ Label = 'forbidden network class';            Pattern = '\b(InetAddress|InetSocketAddress|ServerSocket|MulticastSocket|DatagramSocket|URLClassLoader)\b' },
        @{ Label = 'network / analytics SDK package';    Pattern = '\b(okhttp3|retrofit2|com\.android\.volley|io\.ktor\.client|com\.google\.firebase|com\.google\.android\.gms|com\.amplitude|com\.segment|io\.sentry|com\.appsflyer|com\.adjust\.sdk|com\.facebook\.ads)\b' },
        @{ Label = 'WebView JavaScript enabled';         Pattern = 'setJavaScriptEnabled\s*\(\s*true\s*\)|javaScriptEnabled\s*=\s*true' },
        @{ Label = 'WebView JavaScript bridge';          Pattern = 'addJavascriptInterface\s*\(' },
        @{ Label = 'WebView file access escape';         Pattern = 'setAllow(FileAccessFromFileURLs|UniversalAccessFromFileURLs|ContentAccessFromFileURLs)\s*\(\s*true\s*\)|allowFileAccessFromFileURLs\s*=\s*true|allowUniversalAccessFromFileURLs\s*=\s*true' },
        @{ Label = 'WebView loadUrl other than about:blank'; Pattern = 'loadUrl\s*\(\s*"(?!about:blank")' }
    )
    # Network client APIs are allowed only in update/UpdateClient.kt.
    $restrictedNetworkRules = @(
        @{ Label = 'java.net / javax.net import';        Pattern = '\b(java|javax)\.net\.' },
        @{ Label = 'HTTP / network client class';        Pattern = '\b(HttpURLConnection|HttpsURLConnection|URLConnection|URLClassLoader)\b' }
    )

    $sourceHits = 0
    $nonUpdaterNetworkHits = 0
    foreach ($file in $sourceFiles) {
        $full = [System.IO.Path]::GetFullPath($file.FullName)
        $isUpdaterClient = ($full -eq $updateClientFull)
        $lines = Get-Content -LiteralPath $file.FullName -ErrorAction SilentlyContinue
        if ($null -eq $lines) { continue }
        for ($i = 0; $i -lt $lines.Count; $i++) {
            $line = [string]$lines[$i]
            # Ignore pure line comments to keep docs/explanations harmless.
            $trimmed = $line.TrimStart()
            if ($trimmed.StartsWith('//') -or $trimmed.StartsWith('*') -or $trimmed.StartsWith('/*')) { continue }
            $rel = $file.FullName.Substring($repoRoot.Length).TrimStart('\', '/')
            foreach ($rule in $universalRules) {
                if ($line -match $rule.Pattern) {
                    Write-Fail ("{0}:{1}  {2}  ->  {3}" -f $rel, ($i + 1), $rule.Label, $trimmed)
                    $sourceHits++
                }
            }
            if (-not $isUpdaterClient) {
                foreach ($rule in $restrictedNetworkRules) {
                    if ($line -match $rule.Pattern) {
                        Write-Fail ("{0}:{1}  {2} outside update/UpdateClient.kt  ->  {3}" -f $rel, ($i + 1), $rule.Label, $trimmed)
                        $sourceHits++
                        $nonUpdaterNetworkHits++
                    }
                }
            }
        }
    }
    if ($sourceHits -eq 0) {
        Write-Pass ("Scanned {0} Kotlin/Java files - network APIs only in update/UpdateClient.kt; no WebView escapes or network SDKs" -f $sourceFiles.Count)
    } elseif ($nonUpdaterNetworkHits -eq 0) {
        Write-Info 'Other source-scan findings above still need attention.'
    }
}

# WebView lockdown sanity check: the only WebView must keep JavaScript and network loads off.
$webViewFile = Get-ChildItem -Path $javaRoot -Recurse -File -Include *.kt, *.java -ErrorAction SilentlyContinue |
    Where-Object { (Get-Content -LiteralPath $_.FullName -Raw -ErrorAction SilentlyContinue) -match '\bclass\s+\w*WebViewClient|:\s*WebViewClient\s*\(' }
if ($webViewFile) {
    $text = ($webViewFile | ForEach-Object { Get-Content -LiteralPath $_.FullName -Raw }) -join "`n"
    $hasJsOff = ($text -match 'javaScriptEnabled\s*=\s*false') -or ($text -match 'setJavaScriptEnabled\s*\(\s*false\s*\)')
    $hasNetworkBlock = ($text -match 'blockNetworkLoads\s*=\s*true') -and ($text -match 'blockNetworkImage\s*=\s*true')
    $hasCsp = ($text -match "default-src\s+'none'")
    if ($hasJsOff -and $hasNetworkBlock -and $hasCsp) {
        Write-Pass 'WebView lockdown verified (JavaScript off, network loads blocked, CSP default-src none)'
    } else {
        Write-Fail 'WebView lockdown is incomplete: expected JavaScript off, blockNetworkLoads=true, blockNetworkImage=true and a default-src none CSP'
    }
} else {
    Write-Pass 'No WebView client found - nothing to lock down'
}

# ---------------------------------------------------------------------------------------
# 2. Updater client allowlist and hardening
# ---------------------------------------------------------------------------------------
Write-Section '2. Updater client (HTTPS-only release host allowlist)'

if (-not (Test-Path -LiteralPath $updateClientPath)) {
    Write-Fail 'Missing app/src/main/java/app/inkdark/reader/update/UpdateClient.kt'
} else {
    $ucText = Get-Content -LiteralPath $updateClientPath -Raw

    # The ALLOWED_HOSTS set must match the gate's allowlist exactly.
    if ($ucText -match '(?s)ALLOWED_HOSTS\s*=\s*setOf\((.*?)\)') {
        $declaredHosts = @([regex]::Matches($Matches[1], '"([^"]+)"') | ForEach-Object { $_.Groups[1].Value.ToLowerInvariant() } | Sort-Object)
        $expectedHosts = @($AllowedUpdateHosts | ForEach-Object { $_.ToLowerInvariant() } | Sort-Object)
        if (($declaredHosts -join ',') -eq ($expectedHosts -join ',')) {
            Write-Pass ("Update host allowlist = [{0}]" -f ($AllowedUpdateHosts -join ', '))
        } else {
            Write-Fail ("UpdateClient ALLOWED_HOSTS [{0}] does not match the gate allowlist [{1}]" -f ($declaredHosts -join ', '), ($expectedHosts -join ', '))
        }
    } else {
        Write-Fail 'UpdateClient must declare an explicit ALLOWED_HOSTS setOf(...) allowlist'
    }

    # Every URL literal in the updater must be HTTPS on an allowlisted host.
    $urlMatches = [regex]::Matches($ucText, 'https?://[^\s"''<>\)]+')
    $badUrls = 0
    $seenUrls = 0
    foreach ($m in $urlMatches) {
        $seenUrls++
        $u = $m.Value
        if ($u -notmatch '^https://([^/:?#]+)') {
            Write-Fail ("UpdateClient contains a non-HTTPS URL literal: {0}" -f $u)
            $badUrls++
            continue
        }
        $h = $Matches[1].ToLowerInvariant()
        if ($AllowedUpdateHosts -notcontains $h) {
            Write-Fail ("UpdateClient URL host is not allowlisted: {0}" -f $h)
            $badUrls++
        }
    }
    if ($seenUrls -eq 0) {
        Write-Fail 'UpdateClient has no release URL literal'
    } elseif ($badUrls -eq 0) {
        Write-Pass ("All {0} URL literal(s) in UpdateClient are HTTPS on allowlisted hosts" -f $seenUrls)
    }

    if ($ucText -match 'https://api\.github\.com/repos/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+/releases/latest') {
        Write-Pass 'Latest-release API endpoint is pinned to HTTPS'
    } else {
        Write-Fail 'UpdateClient must pin the latest-release API endpoint over HTTPS'
    }

    $hardening = @(
        @{ Label = 'redirects followed manually'; Check = ($ucText -match 'instanceFollowRedirects\s*=\s*false') },
        @{ Label = 'every redirect hop re-validated'; Check = (($ucText -match 'isValidUpdateUrl\(current\)') -and ($ucText -match 'isValidUpdateUrl\(url\)')) },
        @{ Label = 'HTTPS enforced in URL validator'; Check = ($ucText -match 'equals\("https"') },
        @{ Label = 'download size cap'; Check = ($ucText -match 'MAX_APK_BYTES') },
        @{ Label = 'redirect limit'; Check = ($ucText -match 'MAX_REDIRECTS') },
        @{ Label = 'SHA-256 digest required for APK asset'; Check = ($ucText -match 'parseSha256Digest\(' -and $ucText -match 'missing a checksum') }
    )
    $hardeningHits = 0
    foreach ($h in $hardening) {
        if (-not $h.Check) {
            Write-Fail ("UpdateClient is missing hardening: {0}" -f $h.Label)
            $hardeningHits++
        }
    }
    if ($hardeningHits -eq 0) {
        Write-Pass 'UpdateClient hardening verified (HTTPS-only, validated redirects, size cap, checksum required)'
    }
}

# ---------------------------------------------------------------------------------------
# 3. Update verification before install
# ---------------------------------------------------------------------------------------
Write-Section '3. Update verification (checksum, package, version, signing certificate)'

if (-not (Test-Path -LiteralPath $updateManagerPath)) {
    Write-Fail 'Missing app/src/main/java/app/inkdark/reader/update/UpdateManager.kt'
} else {
    $umText = Get-Content -LiteralPath $updateManagerPath -Raw
    $checks = @(
        @{ Label = 'SHA-256 checksum verification'; Check = (($umText -match 'parseSha256Digest\(') -and ($umText -match 'sha256Hex\(file\)') -and ($umText -match 'MessageDigest\.isEqual')) },
        @{ Label = 'package + version match'; Check = (($umText -match 'getPackageArchiveInfo') -and ($umText -match 'packageName') -and ($umText -match 'versionCodeOf')) },
        @{ Label = 'signing certificate match'; Check = (($umText -match 'signingInfo') -and ($umText -match 'signerDigests') -and ($umText -match 'signed by the same key')) },
        @{ Label = 'verification runs before READY/install'; Check = ($umText -match 'verifyPackage\(dest,\s*release\)') },
        @{ Label = 'system installer handoff'; Check = (($umText -match 'canRequestPackageInstalls') -and ($umText -match 'FileProvider\.getUriForFile') -and ($umText -match 'application/vnd\.android\.package-archive')) },
        @{ Label = 'throttled auto-check with failure retry and version trigger'; Check = (($umText -match 'CHECK_INTERVAL_MS') -and ($umText -match 'RETRY_INTERVAL_MS') -and ($umText -match 'isAutoCheckDue\(') -and ($umText -match 'autoCheckIfDue')) }
    )
    $verifyHits = 0
    foreach ($c in $checks) {
        if (-not $c.Check) {
            Write-Fail ("Update verification missing: {0}" -f $c.Label)
            $verifyHits++
        }
    }
    if ($verifyHits -eq 0) {
        Write-Pass 'Update verification wired (SHA-256, package/version, signing certificate, system installer)'
    }
}

$filePaths = Join-Path $repoRoot 'app/src/main/res/xml/file_paths.xml'
if (Test-Path -LiteralPath $filePaths) {
    $fpText = Get-Content -LiteralPath $filePaths -Raw
    if (($fpText -match 'path="shared/"') -and ($fpText -match 'path="updates/"')) {
        Write-Pass 'FileProvider exposes only cacheDir/shared and cacheDir/updates'
    } else {
        Write-Fail 'file_paths.xml must expose only cache shared/ and updates/ paths'
    }
} else {
    Write-Fail 'Missing app/src/main/res/xml/file_paths.xml'
}

# ---------------------------------------------------------------------------------------
# 4. Gradle dependency scan
# ---------------------------------------------------------------------------------------
Write-Section '4. Dependency declarations (no third-party network / analytics / ad libraries)'

$gradleFiles = @(Get-ChildItem -Path $repoRoot -Recurse -File -Include build.gradle, build.gradle.kts, settings.gradle, settings.gradle.kts -ErrorAction SilentlyContinue |
    Where-Object { $_.FullName -notmatch '[\\/](build|\.gradle)[\\/]' })
$forbiddenDeps = @(
    'okhttp', 'retrofit', 'volley', 'ktor-client', 'firebase', 'play-services', 'gms-',
    'amplitude', 'segment-', 'sentry', 'appsflyer', 'adjust', 'facebook-ads', 'admob', 'glide', 'picasso', 'coil-compose'
)
$depHits = 0
foreach ($g in $gradleFiles) {
    $lines = Get-Content -LiteralPath $g.FullName -ErrorAction SilentlyContinue
    for ($i = 0; $i -lt $lines.Count; $i++) {
        $line = [string]$lines[$i]
        if ($line.TrimStart().StartsWith('//')) { continue }
        foreach ($dep in $forbiddenDeps) {
            if ($line -match ("(?i)" + [regex]::Escape($dep))) {
                $rel = $g.FullName.Substring($repoRoot.Length).TrimStart('\', '/')
                Write-Fail ("{0}:{1}  forbidden dependency '{2}'  ->  {3}" -f $rel, ($i + 1), $dep, $line.Trim())
                $depHits++
            }
        }
    }
}
if ($depHits -eq 0) {
    Write-Pass ("Scanned {0} Gradle files - no third-party network, analytics or ad libraries" -f $gradleFiles.Count)
}

# ---------------------------------------------------------------------------------------
# 5. Source manifest checks
# ---------------------------------------------------------------------------------------
Write-Section '5. Source manifest (app/src/main/AndroidManifest.xml)'

$sourceManifestPath = Join-Path $repoRoot 'app/src/main/AndroidManifest.xml'
if (-not (Test-Path -LiteralPath $sourceManifestPath)) {
    Write-Fail "Missing $sourceManifestPath"
} else {
    try {
        [xml]$src = Get-Content -LiteralPath $sourceManifestPath -Raw
        $srcPerms = @($src.SelectNodes("/*[local-name()='manifest']/*[local-name()='uses-permission' or local-name()='uses-permission-sdk-23' or local-name()='uses-permission-sdk-m']"))
        $srcNames = @($srcPerms | ForEach-Object { $_.GetAttribute('name', $androidNs) } | Sort-Object)
        $expectedNames = @($RequiredSourcePermissions | Sort-Object)
        if (($srcNames -join ',') -eq ($expectedNames -join ',')) {
            Write-Pass 'Source manifest declares exactly INTERNET, REQUEST_INSTALL_PACKAGES and read-only storage permissions'
        } else {
            Write-Fail ("Source manifest permissions must be exactly [INTERNET, REQUEST_INSTALL_PACKAGES, READ_EXTERNAL_STORAGE, MANAGE_EXTERNAL_STORAGE]; found [{0}]" -f ($srcNames -join ', '))
        }
        $readPermNode = $srcPerms | Where-Object { $_.GetAttribute('name', $androidNs) -eq 'android.permission.READ_EXTERNAL_STORAGE' } | Select-Object -First 1
        if ($null -ne $readPermNode -and $readPermNode.GetAttribute('maxSdkVersion', $androidNs) -eq '29') {
            Write-Pass 'READ_EXTERNAL_STORAGE is scoped with android:maxSdkVersion="29" (Android 8-10 only)'
        } else {
            Write-Fail 'READ_EXTERNAL_STORAGE must declare android:maxSdkVersion="29" so Android 11+ uses scoped MANAGE_EXTERNAL_STORAGE instead'
        }
        $managePermNode = $srcPerms | Where-Object { $_.GetAttribute('name', $androidNs) -eq 'android.permission.MANAGE_EXTERNAL_STORAGE' } | Select-Object -First 1
        if ($null -ne $managePermNode -and [string]::IsNullOrEmpty($managePermNode.GetAttribute('maxSdkVersion', $androidNs))) {
            Write-Pass 'MANAGE_EXTERNAL_STORAGE is not capped by maxSdkVersion (optional Android 11+ storage access)'
        } else {
            Write-Fail 'MANAGE_EXTERNAL_STORAGE must be declared without maxSdkVersion for optional Android 11+ storage access'
        }
        $appNode = $src.SelectSingleNode("/*[local-name()='manifest']/*[local-name()='application']")
        if ($null -eq $appNode) {
            Write-Fail 'Source manifest has no <application> node'
        } else {
            $allowBackup = $appNode.GetAttribute('allowBackup', $androidNs)
            $cleartext = $appNode.GetAttribute('usesCleartextTraffic', $androidNs)
            $fullBackup = $appNode.GetAttribute('fullBackupContent', $androidNs)
            $extraction = $appNode.GetAttribute('dataExtractionRules', $androidNs)
            $legacyStorage = $appNode.GetAttribute('requestLegacyExternalStorage', $androidNs)
            if ($allowBackup -eq 'false') { Write-Pass 'android:allowBackup="false"' } else { Write-Fail 'android:allowBackup must be "false"' }
            if ($fullBackup -eq 'false') { Write-Pass 'android:fullBackupContent="false"' } else { Write-Fail 'android:fullBackupContent must be "false"' }
            if (-not [string]::IsNullOrEmpty($extraction)) { Write-Pass "data extraction rules present ($extraction)" } else { Write-Fail 'android:dataExtractionRules must be set so cloud backup and device transfer stay off on Android 12+' }
            if ($cleartext -eq 'false') { Write-Pass 'android:usesCleartextTraffic="false"' } else { Write-Fail 'android:usesCleartextTraffic must be "false"' }
            if ($legacyStorage -eq 'true') { Write-Pass 'android:requestLegacyExternalStorage="true" (Android 10 read-only access)' } else { Write-Fail 'android:requestLegacyExternalStorage must be "true" so read-only access works on Android 10' }
        }
    } catch {
        Write-Fail ("Could not parse source manifest: {0}" -f $_.Exception.Message)
    }
}

# ---------------------------------------------------------------------------------------
# 6. Merged manifest checks
# ---------------------------------------------------------------------------------------
Write-Section '6. Merged manifests (app/build/intermediates)'

$intermediates = Join-Path $repoRoot 'app/build/intermediates'
$mergedManifests = @()
if (Test-Path -LiteralPath $intermediates) {
    $mergedManifests = @(Get-ChildItem -Path $intermediates -Recurse -File -Filter 'AndroidManifest.xml' -ErrorAction SilentlyContinue |
        Where-Object { $_.FullName -match '[\\/](merged_manifests|merged_manifest|packaged_manifests)[\\/]' })
}

if ($mergedManifests.Count -eq 0) {
    Write-Info 'No merged manifests found yet. Run :app:assembleDebug first to enable this check.'
} else {
    foreach ($m in $mergedManifests) {
        $rel = $m.FullName.Substring($repoRoot.Length).TrimStart('\', '/')
        try {
            [xml]$xml = Get-Content -LiteralPath $m.FullName -Raw
        } catch {
            Write-Fail ("{0}: could not parse merged manifest: {1}" -f $rel, $_.Exception.Message)
            continue
        }
        $package = $xml.manifest.GetAttribute('package')
        $perms = @($xml.SelectNodes("/*[local-name()='manifest']/*[local-name()='uses-permission' or local-name()='uses-permission-sdk-23' or local-name()='uses-permission-sdk-m']"))
        $bad = 0
        $names = @()
        foreach ($permNode in $perms) {
            $permName = $permNode.GetAttribute('name', $androidNs)
            $names += $permName
            if (-not (Test-PermissionAllowed -Name $permName -PackageName $package)) {
                Write-Fail ("{0}: unexpected permission {1}" -f $rel, $permName)
                $bad++
            }
        }
        foreach ($required in $RequiredSourcePermissions) {
            if ($names -notcontains $required) {
                Write-Fail ("{0}: missing required permission {1}" -f $rel, $required)
                $bad++
            }
        }
        $mergedReadPerm = $perms | Where-Object { $_.GetAttribute('name', $androidNs) -eq 'android.permission.READ_EXTERNAL_STORAGE' } | Select-Object -First 1
        if ($null -eq $mergedReadPerm -or $mergedReadPerm.GetAttribute('maxSdkVersion', $androidNs) -ne '29') {
            Write-Fail ("{0}: READ_EXTERNAL_STORAGE is not scoped with maxSdkVersion=29" -f $rel)
            $bad++
        }
        $defs = @($xml.SelectNodes("/*[local-name()='manifest']/*[local-name()='permission']"))
        foreach ($d in $defs) {
            $name = $d.GetAttribute('name', $androidNs)
            $level = $d.GetAttribute('protectionLevel', $androidNs)
            if (-not ($name -like '*DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION') -or $level -ne 'signature') {
                Write-Fail ("{0}: unexpected self-defined permission {1} (protectionLevel={2})" -f $rel, $name, $level)
                $bad++
            }
        }
        if ($bad -eq 0) {
            $shown = @($names | Where-Object { $_ -notlike '*DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION' } | Sort-Object -Unique)
            Write-Pass ("{0}: permissions = [{1}]" -f $rel, ($shown -join ', '))
        }
    }
    Write-Info ("Checked {0} merged manifest file(s)" -f $mergedManifests.Count)
}

# ---------------------------------------------------------------------------------------
# 7. Built APK permission check (aapt2 dump permissions)
# ---------------------------------------------------------------------------------------
function Find-Aapt2 {
    $candidates = New-Object 'System.Collections.Generic.List[string]'
    if (-not [string]::IsNullOrEmpty($env:ANDROID_HOME)) { $candidates.Add($env:ANDROID_HOME) | Out-Null }
    if (-not [string]::IsNullOrEmpty($env:ANDROID_SDK_ROOT)) { $candidates.Add($env:ANDROID_SDK_ROOT) | Out-Null }
    $localProps = Join-Path $repoRoot 'local.properties'
    if (Test-Path -LiteralPath $localProps) {
        foreach ($line in Get-Content -LiteralPath $localProps) {
            if ($line -match '^\s*sdk\.dir\s*=\s*(.+?)\s*$') {
                $sdkDir = $Matches[1] -replace '\\\\', '\' -replace '\\:', ':'
                $candidates.Add($sdkDir) | Out-Null
            }
        }
    }
    foreach ($sdk in $candidates) {
        $bt = Join-Path $sdk 'build-tools'
        if (-not (Test-Path -LiteralPath $bt)) { continue }
        $dirs = @(Get-ChildItem -Path $bt -Directory -ErrorAction SilentlyContinue | Sort-Object { try { [version]($_.Name -replace '[^0-9.]', '') } catch { [version]'0.0' } } -Descending)
        foreach ($d in $dirs) {
            foreach ($exe in @('aapt2.exe', 'aapt2', 'aapt.exe', 'aapt')) {
                $p = Join-Path $d.FullName $exe
                if (Test-Path -LiteralPath $p) { return $p }
            }
        }
    }
    return $null
}

Write-Section '7. Built APK permissions (aapt2 dump permissions)'

$apks = @()
if (-not [string]::IsNullOrEmpty($Apk)) {
    if (Test-Path -LiteralPath $Apk) { $apks = @(Get-Item -LiteralPath $Apk) } else { Write-Fail "APK not found: $Apk" }
} elseif (-not $SkipApk) {
    $apkRoot = Join-Path $repoRoot 'app/build/outputs/apk'
    if (Test-Path -LiteralPath $apkRoot) {
        $apks = @(Get-ChildItem -Path $apkRoot -Recurse -File -Filter '*.apk' -ErrorAction SilentlyContinue)
    }
}

if ($apks.Count -eq 0) {
    if ($SkipApk) {
        Write-Info 'APK scan skipped (-SkipApk).'
    } else {
        Write-Info 'No built APK found. Run :app:assembleDebug (or :app:assembleRelease) and re-run to scan the final packages.'
    }
} else {
    $aapt = Find-Aapt2
    if ($null -eq $aapt) {
        Write-Fail 'Built APK(s) found but aapt2 could not be located. Set ANDROID_HOME or add aapt2 to PATH.'
    } else {
        Write-Info ("Using {0}" -f $aapt)
        foreach ($apkItem in $apks) {
            $rel = $apkItem.FullName.Substring($repoRoot.Length).TrimStart('\', '/')
            $output = & $aapt dump permissions $apkItem.FullName 2>&1 | Out-String
            if ($LASTEXITCODE -ne 0) {
                Write-Fail ("{0}: aapt dump failed: {1}" -f $rel, $output.Trim())
                continue
            }
            $permNames = @()
            $selfPermNames = @()
            foreach ($line in ($output -split "`r?`n")) {
                $t = $line.Trim()
                if ($t -match "^uses-permission:\s*name='([^']+)'") { $permNames += $Matches[1] }
                elseif ($t -match "^permission:\s*name='([^']+)'") { $selfPermNames += $Matches[1] }
            }
            $bad = 0
            foreach ($n in $permNames) {
                if (-not (Test-PermissionAllowed -Name $n -PackageName '')) {
                    Write-Fail ("{0}: APK requests a forbidden/unexpected permission: {1}" -f $rel, $n)
                    $bad++
                }
            }
            foreach ($required in $RequiredSourcePermissions) {
                if ($permNames -notcontains $required) {
                    Write-Fail ("{0}: APK is missing required permission {1}" -f $rel, $required)
                    $bad++
                }
            }
            foreach ($n in $selfPermNames) {
                if ($n -notlike '*DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION') {
                    Write-Fail ("{0}: APK defines an unexpected permission: {1}" -f $rel, $n)
                    $bad++
                }
            }
            if ($bad -eq 0) {
                $shown = @($permNames | Where-Object { $_ -notlike '*DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION' } | Sort-Object -Unique)
                Write-Pass ("{0}: permissions = [{1}]  (update-only network, optional read-only storage access)" -f $rel, ($shown -join ', '))
            }
        }
    }
}

# ---------------------------------------------------------------------------------------
# Summary
# ---------------------------------------------------------------------------------------
Write-Host ''
if ($script:Failures.Count -eq 0) {
    Write-Host ("PRIVACY GATE PASSED - {0} checks, 0 failures." -f $script:Passed) -ForegroundColor Green
    Write-Host 'Reading, decoding and extraction stay on-device. Network access is limited to verified signed updates from the allowlisted release channel.' -ForegroundColor Green
    exit 0
} else {
    Write-Host ("PRIVACY GATE FAILED - {0} failure(s):" -f $script:Failures.Count) -ForegroundColor Red
    foreach ($f in $script:Failures) { Write-Host ("  - {0}" -f $f) -ForegroundColor Red }
    exit 1
}

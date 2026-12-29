[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$OutputPath,
    [string]$WindowTitle = '',
    [string]$ProcessName = 'WeChatAppEx',
    [int]$MaxTextNodes = 5000
)

# Windows desktop reader for the WeChat mini-program host (WMPF / WeChatAppEx).
# This script only reads the visible UI Automation text of an already-open
# mini-program window. It never sends input, never accesses chat databases,
# never reads the clipboard and never makes a network request.
$ErrorActionPreference = 'Stop'
$utf8 = New-Object System.Text.UTF8Encoding($false)

function Write-ReaderResult {
    param([System.Collections.IDictionary]$Result, [int]$ExitCode = 0)
    $json = $Result | ConvertTo-Json -Depth 8 -Compress
    [System.IO.File]::WriteAllText($OutputPath, $json, $utf8)
    exit $ExitCode
}

try {
    Add-Type -AssemblyName UIAutomationClient
    Add-Type -AssemblyName UIAutomationTypes

    $root = [System.Windows.Automation.AutomationElement]::RootElement
    $children = $root.FindAll(
        [System.Windows.Automation.TreeScope]::Children,
        [System.Windows.Automation.Condition]::TrueCondition
    )

    $candidates = New-Object System.Collections.Generic.List[object]
    $matched = New-Object System.Collections.Generic.List[object]

    foreach ($window in $children) {
        try {
            if ($window.Current.ControlType -ne [System.Windows.Automation.ControlType]::Window) { continue }
            $windowProcessId = $window.Current.ProcessId
            $ownerName = ''
            try { $ownerName = (Get-Process -Id $windowProcessId -ErrorAction Stop).ProcessName } catch { }
            if ($ProcessName -and ($ownerName -ine $ProcessName)) { continue }

            $rect = $window.Current.BoundingRectangle
            if ([double]::IsInfinity($rect.Width) -or [double]::IsNaN($rect.Width)) { continue }
            if ($rect.Width -le 0 -or $rect.Height -le 0) { continue }

            $name = $window.Current.Name
            $info = [ordered]@{
                title      = $name
                process    = $ownerName
                processId  = $windowProcessId
                width      = [int]$rect.Width
                height     = [int]$rect.Height
                offscreen  = [bool]$window.Current.IsOffscreen
            }
            $candidates.Add([pscustomobject]$info)
            if ($WindowTitle -and ($name -ine $WindowTitle)) { continue }
            $matched.Add($window)
        } catch {
            # A closing window or a provider that fails to expose Current must
            # not hide the other candidates.
        }
    }

    if ($matched.Count -eq 0) {
        Write-ReaderResult ([ordered]@{
            ok          = $false
            code        = 'WINDOW_NOT_FOUND'
            message     = 'No matching WeChat mini-program window was found.'
            windowTitle = $WindowTitle
            processName = $ProcessName
            candidates  = @($candidates.ToArray())
        })
    }

    # Prefer an on-screen window; among those prefer the largest one.
    $chosen = $null
    $bestScore = -1.0
    foreach ($candidateWindow in $matched) {
        try {
            $rect = $candidateWindow.Current.BoundingRectangle
            $score = [double]$rect.Width * [double]$rect.Height
            if (-not $candidateWindow.Current.IsOffscreen) { $score += 100000000.0 }
            if ($score -gt $bestScore) {
                $bestScore = $score
                $chosen = $candidateWindow
            }
        } catch { }
    }
    if ($null -eq $chosen) {
        Write-ReaderResult ([ordered]@{
            ok          = $false
            code        = 'WINDOW_NOT_FOUND'
            message     = 'Matching window disappeared before it could be read.'
            windowTitle = $WindowTitle
            processName = $ProcessName
            candidates  = @($candidates.ToArray())
        })
    }

    $textCondition = New-Object System.Windows.Automation.PropertyCondition(
        [System.Windows.Automation.AutomationElement]::ControlTypeProperty,
        [System.Windows.Automation.ControlType]::Text
    )
    $nodes = $chosen.FindAll([System.Windows.Automation.TreeScope]::Descendants, $textCondition)
    $texts = New-Object System.Collections.Generic.List[string]
    $nodeCount = 0
    foreach ($node in $nodes) {
        $nodeCount++
        if ($texts.Count -ge $MaxTextNodes) { break }
        try {
            $nodeName = $node.Current.Name
            if (-not [string]::IsNullOrWhiteSpace($nodeName)) { $texts.Add($nodeName) }
        } catch {
            # A node can go stale while the mini-program re-renders; keep the rest.
        }
    }

    $ownerId = $chosen.Current.ProcessId
    $ownerProcess = ''
    try { $ownerProcess = (Get-Process -Id $ownerId -ErrorAction Stop).ProcessName } catch { }
    $chosenRect = $chosen.Current.BoundingRectangle

    # The product H5 document's ValuePattern value is its current URL. Never
    # return that URL (it contains share tickets); keep only two numeric ids
    # from the official Kuaishou goods-detail URL to scope media cache lookup.
    $pageProductId = ''
    $pageSellerId = ''
    try {
        $documentCondition = New-Object System.Windows.Automation.PropertyCondition(
            [System.Windows.Automation.AutomationElement]::ControlTypeProperty,
            [System.Windows.Automation.ControlType]::Document
        )
        $documents = $chosen.FindAll([System.Windows.Automation.TreeScope]::Descendants, $documentCondition)
        foreach ($document in $documents) {
            try {
                $valuePattern = $null
                $hasValue = $document.TryGetCurrentPattern([System.Windows.Automation.ValuePattern]::Pattern, [ref]$valuePattern)
                if (-not $hasValue) { continue }
                $documentUrl = [string]$valuePattern.Current.Value
                if ($documentUrl -notmatch '^https://app\.kwaixiaodian\.com/web/kwaishop-goods-detail-page-app\?') { continue }
                $productMatch = [regex]::Match($documentUrl, '[?&]id=([0-9]{6,24})(?:&|$)')
                $sellerMatch = [regex]::Match($documentUrl, '[?&]paramSellerId=([0-9]{6,24})(?:&|$)')
                if ($productMatch.Success -and $sellerMatch.Success) {
                    $pageProductId = $productMatch.Groups[1].Value
                    $pageSellerId = $sellerMatch.Groups[1].Value
                    break
                }
            } catch { }
        }
    } catch { }

    Write-ReaderResult ([ordered]@{
        ok          = $true
        code        = 'OK'
        windowTitle = $chosen.Current.Name
        processName = $ownerProcess
        processId   = $ownerId
        pageProductId = $pageProductId
        pageSellerId  = $pageSellerId
        width       = [int]$chosenRect.Width
        height      = [int]$chosenRect.Height
        capturedAt  = [DateTime]::UtcNow.ToString('o')
        textCount   = $texts.Count
        nodeCount   = $nodeCount
        texts       = @($texts.ToArray())
    })
} catch {
    try {
        Write-ReaderResult ([ordered]@{
            ok      = $false
            code    = 'READER_ERROR'
            message = ($_.Exception.GetType().Name + ': ' + $_.Exception.Message)
        }) 2 | Out-Null
    } catch { }
    exit 2
}

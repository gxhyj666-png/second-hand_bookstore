<#
.SYNOPSIS
  生成演示用的教材实拍图与证件示意图片，输出到 web/public/demo/。

.DESCRIPTION
  演示数据（DataInitializer）里商品的 cover_url 指向 demo/books/<序号>/cover.jpg，
  另外 6 张内页是 back/pubdate/p1..p4；认证材料指向 demo/id-front.jpg 等。
  这些文件放在 web/public 下，Vite 构建时原样拷进 dist，Nginx 直接按静态资源返回，
  所以详情页、我的发布、店铺页都能真的显示图片，而不是一片空白。

  仓库里不提交二进制素材时，随时可以重新跑本脚本生成（幂等，覆盖同名文件）。

.EXAMPLE
  powershell -NoProfile -ExecutionPolicy Bypass -File tools\gen-demo-media.ps1
#>
param(
  [string]$OutDir = (Join-Path $PSScriptRoot '..\web\public\demo')
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$OutDir = [IO.Path]::GetFullPath($OutDir)
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

$W = 900
$H = 1200
$brand = [System.Drawing.Color]::FromArgb(31, 106, 77)
$brandLight = [System.Drawing.Color]::FromArgb(233, 244, 238)
$ink = [System.Drawing.Color]::FromArgb(22, 32, 28)
$muted = [System.Drawing.Color]::FromArgb(120, 133, 126)
$paper = [System.Drawing.Color]::FromArgb(252, 251, 247)

function New-Font([string]$name, [int]$size, [System.Drawing.FontStyle]$style = [System.Drawing.FontStyle]::Regular) {
  New-Object System.Drawing.Font($name, $size, $style, [System.Drawing.GraphicsUnit]::Pixel)
}

function New-Canvas([System.Drawing.Color]$from, [System.Drawing.Color]$to) {
  $bmp = New-Object System.Drawing.Bitmap($W, $H)
  $g = [System.Drawing.Graphics]::FromImage($bmp)
  $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
  $g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::ClearTypeGridFit
  $rect = New-Object System.Drawing.Rectangle(0, 0, $W, $H)
  $brush = New-Object System.Drawing.Drawing2D.LinearGradientBrush($rect, $from, $to, 45.0)
  $g.FillRectangle($brush, $rect)
  $brush.Dispose()
  return @{ Bitmap = $bmp; Graphics = $g }
}

function Split-Text([System.Drawing.Graphics]$g, [string]$text, [System.Drawing.Font]$font, [int]$maxWidth) {
  $lines = New-Object System.Collections.Generic.List[string]
  $buf = ''
  foreach ($ch in $text.ToCharArray()) {
    $candidate = $buf + $ch
    if ($g.MeasureString($candidate, $font).Width -gt $maxWidth -and $buf.Length -gt 0) {
      $lines.Add($buf)
      $buf = [string]$ch
    } else {
      $buf = $candidate
    }
  }
  if ($buf.Length -gt 0) { $lines.Add($buf) }
  return $lines
}

function Draw-Wrapped($g, [string]$text, $font, $brush, [int]$x, [int]$y, [int]$maxWidth, [int]$lineHeight) {
  $lines = Split-Text $g $text $font $maxWidth
  $cy = $y
  foreach ($line in $lines) {
    $g.DrawString($line, $font, $brush, $x, $cy)
    $cy += $lineHeight
  }
  return $cy
}

function Save-Bitmap($canvas, [string]$path, [int]$quality = 86) {
  $codec = [System.Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() |
    Where-Object { $_.MimeType -eq 'image/jpeg' }
  $params = New-Object System.Drawing.Imaging.EncoderParameters(1)
  $params.Param[0] = New-Object System.Drawing.Imaging.EncoderParameter(
    [System.Drawing.Imaging.Encoder]::Quality, [long]$quality)
  $canvas.Bitmap.Save($path, $codec, $params)
  $canvas.Graphics.Dispose()
  $canvas.Bitmap.Dispose()
  $params.Dispose()
}

function New-Cover([string]$path, [string]$title, [string]$author, [string]$publisher, [string]$edition) {
  $c = New-Canvas ([System.Drawing.Color]::FromArgb(240, 246, 241)) ([System.Drawing.Color]::FromArgb(214, 233, 222))
  $g = $c.Graphics
  # 书的投影 + 封面
  $shadow = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(38, 0, 0, 0))
  $g.FillRectangle($shadow, (New-Object System.Drawing.Rectangle(150, 130, 640, 940)))
  $shadow.Dispose()
  $coverRect = New-Object System.Drawing.Rectangle(130, 110, 640, 940)
  $coverBrush = New-Object System.Drawing.SolidBrush($brand)
  $g.FillRectangle($coverBrush, $coverRect)
  $coverBrush.Dispose()
  $pen = New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(255, 255, 255, 60), 3)
  $g.DrawRectangle($pen, $coverRect)
  $pen.Dispose()

  $white = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::White)
  $fTitle = New-Font 'Microsoft YaHei' 54 ([System.Drawing.FontStyle]::Bold)
  $fAuthor = New-Font 'Microsoft YaHei' 28
  $fPub = New-Font 'Microsoft YaHei' 24
  $fTag = New-Font 'Microsoft YaHei' 22

  $y = Draw-Wrapped $g $title $fTitle $white 185 250 540 72
  $g.DrawLine((New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(120, 255, 255, 255), 2)), 185, ($y + 30), 640, ($y + 30))
  $g.DrawString($author, $fAuthor, $white, 185, ($y + 60))
  $g.DrawString($publisher, $fPub, $white, 185, ($y + 110))
  if ($edition) { $g.DrawString($edition, $fPub, $white, 185, ($y + 152)) }
  $g.DrawString('校园二手教材 · 实拍示意', $fTag, $white, 185, 960)

  $g.DrawString('教材实拍', $fTag, (New-Object System.Drawing.SolidBrush($muted)), 130, 1085)
  $fTitle.Dispose(); $fAuthor.Dispose(); $fPub.Dispose(); $fTag.Dispose(); $white.Dispose()
  Save-Bitmap $c $path
}

function New-Back([string]$path, [string]$title, [string]$isbn) {
  $c = New-Canvas $paper ([System.Drawing.Color]::FromArgb(238, 238, 232))
  $g = $c.Graphics
  $inkBrush = New-Object System.Drawing.SolidBrush($ink)
  $mutedBrush = New-Object System.Drawing.SolidBrush($muted)
  $fTitle = New-Font 'Microsoft YaHei' 34 ([System.Drawing.FontStyle]::Bold)
  $fText = New-Font 'Microsoft YaHei' 24
  $g.DrawString('封底', $fTitle, $inkBrush, 90, 90)
  $g.DrawString($title, $fText, $mutedBrush, 90, 165)
  # 条形码
  $rand = New-Object System.Random(17)
  $x = 210
  $bar = New-Object System.Drawing.SolidBrush($ink)
  while ($x -lt 690) {
    $wBar = $rand.Next(3, 13)
    if ($rand.Next(0, 3) -ne 0) { $g.FillRectangle($bar, $x, 720, $wBar, 210) }
    $x += $wBar + $rand.Next(3, 11)
  }
  $bar.Dispose()
  $fSmall = New-Font 'Consolas' 26
  $g.DrawString($isbn, $fSmall, $inkBrush, 250, 950)
  $g.DrawString('978-7-04-000000-0', (New-Font 'Microsoft YaHei' 20), $mutedBrush, 90, 1060)
  $fTitle.Dispose(); $fText.Dispose(); $fSmall.Dispose(); $inkBrush.Dispose(); $mutedBrush.Dispose()
  Save-Bitmap $c $path
}

function New-PubDate([string]$path, [string]$title, [string]$author, [string]$publisher, [string]$edition,
                     [string]$isbn, [string]$price) {
  $c = New-Canvas $paper ([System.Drawing.Color]::FromArgb(240, 240, 234))
  $g = $c.Graphics
  $inkBrush = New-Object System.Drawing.SolidBrush($ink)
  $mutedBrush = New-Object System.Drawing.SolidBrush($muted)
  $fHead = New-Font 'Microsoft YaHei' 30 ([System.Drawing.FontStyle]::Bold)
  $fLine = New-Font 'Microsoft YaHei' 24
  $g.DrawString('版权页 / 出版信息', $fHead, $inkBrush, 90, 80)
  $rows = @(
    @('书　　名', $title),
    @('作　　者', $author),
    @('出 版 社', $publisher),
    @('版　　次', $edition),
    @('I S B N', $isbn),
    @('定　　价', $price)
  )
  $y = 200
  foreach ($row in $rows) {
    $g.DrawString($row[0], $fLine, $mutedBrush, 90, $y)
    $null = Draw-Wrapped $g $row[1] $fLine $inkBrush 300 $y 510 40
    $y += 110
  }
  $g.DrawLine((New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(60, 0, 0, 0), 2)), 90, 980, 810, 980)
  $g.DrawString('本书由同窗书演示数据生成，仅用于展示实拍图排版。', (New-Font 'Microsoft YaHei' 20), $mutedBrush, 90, 1010)
  $fHead.Dispose(); $fLine.Dispose(); $inkBrush.Dispose(); $mutedBrush.Dispose()
  Save-Bitmap $c $path
}

function New-Page([string]$path, [string]$title, [int]$pageNo, [string]$chapter, [bool]$hasNote) {
  $c = New-Canvas $paper ([System.Drawing.Color]::FromArgb(246, 243, 236))
  $g = $c.Graphics
  $inkBrush = New-Object System.Drawing.SolidBrush($ink)
  $mutedBrush = New-Object System.Drawing.SolidBrush($muted)
  $fHead = New-Font 'Microsoft YaHei' 32 ([System.Drawing.FontStyle]::Bold)
  $fBody = New-Font 'Microsoft YaHei' 22
  $fSmall = New-Font 'Microsoft YaHei' 18
  $g.DrawString($chapter, $fHead, $inkBrush, 90, 90)
  $g.DrawString($title, $fSmall, $mutedBrush, 90, 145)
  $y = 215
  $lines = 22
  for ($i = 0; $i -lt $lines; $i++) {
    $w = 620 - (($i * 37) % 150)
    $g.FillRectangle((New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(70, 60, 72, 66))), 90, $y, $w, 12)
    $y += 38
  }
  if ($hasNote) {
    # 荧光笔标注 + 手写批注，模拟"有笔记"的实拍
    $hl = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(90, 255, 214, 92))
    $g.FillRectangle($hl, 78, 330, 520, 34)
    $hl.Dispose()
    $note = New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(150, 226, 84, 42), 3)
    $g.DrawLine($note, 380, 700, 700, 660)
    $g.DrawString('重点：考试常考', $fSmall, (New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(170, 226, 84, 42))), 470, 615)
    $note.Dispose()
  }
  $g.DrawString("— " + $pageNo + " —", $fSmall, $mutedBrush, 400, 1120)
  $fHead.Dispose(); $fBody.Dispose(); $fSmall.Dispose(); $inkBrush.Dispose(); $mutedBrush.Dispose()
  Save-Bitmap $c $path
}

function New-Doc([string]$path, [string]$heading, [string[]]$lines, [string]$seal) {
  $c = New-Canvas ([System.Drawing.Color]::FromArgb(244, 247, 245)) ([System.Drawing.Color]::FromArgb(230, 236, 231))
  $g = $c.Graphics
  $card = New-Object System.Drawing.Rectangle(90, 120, 720, 960)
  $g.FillRectangle((New-Object System.Drawing.SolidBrush([System.Drawing.Color]::White)), $card)
  $g.DrawRectangle((New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(40, 31, 106, 77), 2)), $card)
  $inkBrush = New-Object System.Drawing.SolidBrush($ink)
  $mutedBrush = New-Object System.Drawing.SolidBrush($muted)
  $fHead = New-Font 'Microsoft YaHei' 34 ([System.Drawing.FontStyle]::Bold)
  $fLine = New-Font 'Microsoft YaHei' 24
  $g.DrawString($heading, $fHead, $inkBrush, 130, 190)
  $y = 300
  foreach ($line in $lines) {
    $g.DrawString($line, $fLine, $mutedBrush, 130, $y)
    $y += 70
  }
  $sealBrush = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(220, 31, 106, 77))
  $g.FillEllipse($sealBrush, 560, 800, 190, 190)
  $g.DrawString($seal, (New-Font 'Microsoft YaHei' 20), (New-Object System.Drawing.SolidBrush([System.Drawing.Color]::White)), 600, 875)
  $sealBrush.Dispose()
  $fHead.Dispose(); $fLine.Dispose(); $inkBrush.Dispose(); $mutedBrush.Dispose()
  Save-Bitmap $c $path
}

# 与 DataInitializer 里 10 条演示商品一一对应（顺序即插入顺序）
$books = @(
  @{ title = '高等数学（第七版）上册'; author = '同济大学数学系'; pub = '高等教育出版社'; edition = '第七版'; isbn = '9787040396638'; price = '49.80'; chapter = '第一章 函数与极限'; note = $true },
  @{ title = '数据结构（C 语言版）'; author = '严蔚敏 吴伟民'; pub = '清华大学出版社'; edition = '第二版'; isbn = '9787302584957'; price = '39.00'; chapter = '第三章 栈和队列'; note = $true },
  @{ title = '计算机网络：自顶向下方法'; author = 'James F. Kurose'; pub = '机械工业出版社'; edition = '第七版'; isbn = '9787111544937'; price = '89.00'; chapter = '第二章 应用层'; note = $false },
  @{ title = '新视野大学英语 读写教程 1'; author = '郑树棠'; pub = '外语教学与研究出版社'; edition = '第四版'; isbn = '9787513531603'; price = '45.90'; chapter = 'Unit 2 Campus Life'; note = $false },
  @{ title = '线性代数（第六版）'; author = '同济大学数学系'; pub = '高等教育出版社'; edition = '第六版'; isbn = '9787040396645'; price = '28.00'; chapter = '第二章 矩阵及其运算'; note = $false },
  @{ title = '概率论与数理统计'; author = '盛骤'; pub = '高等教育出版社'; edition = '第五版'; isbn = '9787040506969'; price = '36.50'; chapter = '第四章 随机变量的数字特征'; note = $true },
  @{ title = '高等数学（第七版）上册'; author = '同济大学数学系'; pub = '高等教育出版社'; edition = '第七版'; isbn = '9787040396638'; price = '49.80'; chapter = '第一章 函数与极限'; note = $false },
  @{ title = 'Python 编程：从入门到实践'; author = 'Eric Matthes'; pub = '人民邮电出版社'; edition = '第三版'; isbn = '9787115428028'; price = '79.80'; chapter = '第八章 函数'; note = $false },
  @{ title = '大学英语语法教程'; author = '李静'; pub = '外语教学与研究出版社'; edition = '第三版'; isbn = '9787513531993'; price = '32.00'; chapter = 'Unit 4 从句'; note = $false },
  @{ title = '线性代数（第六版）'; author = '同济大学数学系'; pub = '高等教育出版社'; edition = '第六版'; isbn = '9787040396645'; price = '28.00'; chapter = '第三章 向量组的线性相关性'; note = $true }
)

$n = 0
foreach ($b in $books) {
  $n++
  $dir = Join-Path $OutDir ("books\" + $n)
  New-Item -ItemType Directory -Force -Path $dir | Out-Null
  New-Cover    (Join-Path $dir 'cover.jpg')   $b.title $b.author $b.pub $b.edition
  New-Back     (Join-Path $dir 'back.jpg')    $b.title $b.isbn
  New-PubDate  (Join-Path $dir 'pubdate.jpg') $b.title $b.author $b.pub $b.edition $b.isbn $b.price
  New-Page     (Join-Path $dir 'p1.jpg') $b.title 3  $b.chapter $b.note
  New-Page     (Join-Path $dir 'p2.jpg') $b.title 24 '第二章 课后习题' $b.note
  New-Page     (Join-Path $dir 'p3.jpg') $b.title 57 '第三章 重点公式' $b.note
  New-Page     (Join-Path $dir 'p4.jpg') $b.title 88 '第四章 复习提纲' $false
  Write-Host ("[cover] {0}/cover.jpg  {1}" -f $n, $b.title)
}

# 认证材料示意（我的认证页会直接展示这几张）
New-Doc (Join-Path $OutDir 'id-front.jpg') '居民身份证（正面）' @('姓　　名：张同学', '性　　别：男　　民族：汉', '出生日期：2003 年 05 月 12 日', '住　　址：广西桂林市七星区金鸡路 2 号', '公民身份号码：450305200305120011') '示意'
New-Doc (Join-Path $OutDir 'id-back.jpg') '居民身份证（背面）' @('签发机关：桂林市公安局七星分局', '有效期限：2021.06.01 - 2031.06.01') '示意'
New-Doc (Join-Path $OutDir 'student-cover.jpg') '桂林航天工业学院 学生证' @('学　　校：桂林航天工业学院', '学　　院：计算机科学与工程学院', '专　　业：软件工程', '姓　　名：张同学', '学　　号：2023001122') '教务'
New-Doc (Join-Path $OutDir 'student-info.jpg') '学生证 信息页' @('入学时间：2023 年 09 月', '学　　制：四年制本科', '预计毕业：2027 年 06 月', '学院盖章：计算机科学与工程学院', '注册状态：2025-2026 学年已注册') '注册'
New-Doc (Join-Path $OutDir 'license.jpg') '营业执照（示意）' @('名　　称：同窗书·教材小铺', '类　　型：个体工商户', '经营范围：二手图书零售、教材回收', '经营场所：桂林航天工业学院 后勤集团', '统一社会信用代码：92450305MA5XXXXXX') '登记'

$count = (Get-ChildItem $OutDir -Recurse -File).Count
$size = [Math]::Round(((Get-ChildItem $OutDir -Recurse -File | Measure-Object Length -Sum).Sum / 1KB), 0)
Write-Host ("[done] {0} 个文件 / {1} KB → {2}" -f $count, $size, $OutDir)

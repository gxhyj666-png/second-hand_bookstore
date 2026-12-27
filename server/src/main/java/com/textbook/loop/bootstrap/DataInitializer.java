package com.textbook.loop.bootstrap;

import com.textbook.loop.common.SchoolCatalog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 首次启动灌入演示数据（幂等：sys_user 非空即跳过）。
 * 之所以用 JdbcTemplate 而不是 Mapper：种子数据都是"一次性、强形态"的固定行，
 * SQL 列名与 db/schema.sql 一一对应，改 schema 时改动点集中在这里。
 */
@Component
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final JdbcTemplate jdbc;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    /** 上传文件落盘目录（与 FileController 同源），用来判断库里记录的图片是否还在 */
    private final java.nio.file.Path uploadRoot;
    /** 演示商品序号，用于挑选 demo/books/<序号>/ 下那套实拍图 */
    private int listingSeq = 0;

    /** 演示专业 → 教育部本科专业代码（2020 版专业目录），播种/迁移老库时回填 sys_school_major.code。 */
    private static final Map<String, String> MAJOR_CODES = Map.ofEntries(
            Map.entry("工业工程", "120701"), Map.entry("物流管理", "120601"), Map.entry("物流工程", "120602"),
            Map.entry("大数据管理与应用", "120108T"), Map.entry("财务管理", "120204"),
            Map.entry("人力资源管理", "120206"), Map.entry("旅游管理与服务教育", "120904T"),
            Map.entry("航空服务艺术与管理", "130208T"), Map.entry("播音与主持艺术", "130309"),
            Map.entry("酒店管理", "120902"), Map.entry("智能制造工程", "080213T"),
            Map.entry("机械电子工程", "080204"), Map.entry("材料成型及控制工程", "080203"),
            Map.entry("机械设计制造及其自动化", "080202"), Map.entry("人工智能", "080717T"),
            Map.entry("通信工程", "080703"), Map.entry("电子信息工程", "080701"),
            Map.entry("自动化", "080801"), Map.entry("测控技术与仪器", "080301"),
            Map.entry("新能源汽车工程", "080216T"), Map.entry("车辆工程", "080207"),
            Map.entry("汽车服务工程", "080208"), Map.entry("建筑环境与能源应用工程", "081002"),
            Map.entry("能源与动力工程", "080501"), Map.entry("工程管理", "120103"),
            Map.entry("安全工程", "082901"), Map.entry("软件工程", "080902"),
            Map.entry("计算机科学与技术", "080901"), Map.entry("空间信息与数字技术", "080908T"),
            Map.entry("物联网工程", "080905"), Map.entry("商务英语", "050262"),
            Map.entry("汉语国际教育", "050103"), Map.entry("国际商务", "120205"),
            Map.entry("数字媒体艺术", "130508"), Map.entry("视觉传达设计", "130502"),
            Map.entry("产品设计", "130504"), Map.entry("数据科学与大数据技术", "080910T"),
            Map.entry("无人驾驶航空器系统工程", "082009T"), Map.entry("飞行器质量与可靠性", "082006T"),
            Map.entry("飞行器制造工程", "082003"), Map.entry("飞行器动力工程", "082004"),
            Map.entry("信息安全", "080904K"), Map.entry("会计学", "120203K"),
            Map.entry("市场营销", "120202"), Map.entry("金融学", "020301K"),
            Map.entry("国际经济与贸易", "020401"), Map.entry("工商管理", "120201K"));

    /** 平台通用年级 → 年级编码（01-09，教育部学制阶段顺序）。 */
    private static final String[][] GRADE_CODES = {
            {"大一", "01"}, {"大二", "02"}, {"大三", "03"}, {"大四", "04"},
            {"研一", "05"}, {"研二", "06"}, {"研三", "07"}, {"博士", "08"}, {"博士后", "09"}
    };

    /**
     * 广西 47 所高校种子（2025 年教育部全国普通高等学校名单 + 校友会 2025 广西排名）：
     * 本科优先按排名纳入全部 41 所本科，再用校友会广西高职排名前 6 的专科补足 47 所。
     * 列：学校名称 | 教育部学校标识码 | 所在城市 | 办学层次 | 学校标签 | 排名说明（写入学校介绍）。
     */
    private static final String[][] GX_SCHOOLS = {
            // ---- 公办本科（按校友会 2025 广西大学排名，全国名次升序）----
            {"广西大学", "4145010593", "南宁", "UNDERGRADUATE", "211,双一流,公办,本科,综合",
                    "校友会2025广西壮族自治区大学排名第1位（全国第120名）"},
            {"广西师范大学", "4145010602", "桂林", "UNDERGRADUATE", "公办,本科,师范",
                    "校友会2025广西壮族自治区大学排名第2位（全国第154名）"},
            {"桂林理工大学", "4145010596", "桂林", "UNDERGRADUATE", "公办,本科,理工",
                    "校友会2025广西壮族自治区大学排名第3位（全国第159名）"},
            {"广西医科大学", "4145010598", "南宁", "UNDERGRADUATE", "公办,本科,医科",
                    "校友会2025广西壮族自治区大学排名第4位（全国第180名）"},
            {"桂林电子科技大学", "4145010595", "桂林", "UNDERGRADUATE", "公办,本科,理工",
                    "校友会2025广西壮族自治区大学排名第5位（全国第219名）"},
            {"广西民族大学", "4145010608", "南宁", "UNDERGRADUATE", "公办,本科,综合",
                    "校友会2025广西壮族自治区大学排名第6位（全国第225名）"},
            {"南宁师范大学", "4145010603", "南宁", "UNDERGRADUATE", "公办,本科,师范",
                    "校友会2025广西壮族自治区大学排名第7位（全国第245名）"},
            {"广西中医药大学", "4145010600", "南宁", "UNDERGRADUATE", "公办,本科,医科",
                    "校友会2025广西壮族自治区大学排名第8位（全国第247名）"},
            {"广西艺术学院", "4145010607", "南宁", "UNDERGRADUATE", "公办,本科,艺术",
                    "校友会2025广西壮族自治区大学排名第9位（全国第290名）"},
            {"广西科技大学", "4145010594", "柳州", "UNDERGRADUATE", "公办,本科,理工",
                    "校友会2025广西壮族自治区大学排名第10位（全国第314名）"},
            {"桂林医科大学", "4145010601", "桂林", "UNDERGRADUATE", "公办,本科,医科",
                    "校友会2025广西壮族自治区大学排名第11位（全国第342名）"},
            {"广西财经学院", "4145011548", "南宁", "UNDERGRADUATE", "公办,本科,财经",
                    "校友会2025广西壮族自治区大学排名第12位（全国第349名）"},
            {"右江民族医学院", "4145010599", "百色", "UNDERGRADUATE", "公办,本科,医科",
                    "校友会2025广西壮族自治区大学排名第13位（全国第353名）"},
            {"北部湾大学", "4145011607", "钦州", "UNDERGRADUATE", "公办,本科,综合",
                    "校友会2025广西壮族自治区大学排名第14位（全国第363名）"},
            {"贺州学院", "4145011838", "贺州", "UNDERGRADUATE", "公办,本科,综合",
                    "校友会2025广西壮族自治区大学排名第15位（全国第409名）"},
            {"桂林航天工业学院", "4145011825", "桂林", "UNDERGRADUATE", "公办,本科,理工",
                    "校友会2025广西壮族自治区大学排名第16位（全国第421名）"},
            {"百色学院", "4145010609", "百色", "UNDERGRADUATE", "公办,本科,综合",
                    "校友会2025广西壮族自治区大学排名第17位（全国第421名）"},
            {"梧州学院", "4145011354", "梧州", "UNDERGRADUATE", "公办,本科,综合",
                    "校友会2025广西壮族自治区大学排名第18位（全国第421名）"},
            {"玉林师范学院", "4145010606", "玉林", "UNDERGRADUATE", "公办,本科,师范",
                    "校友会2025广西壮族自治区大学排名第19位（全国第421名）"},
            {"河池学院", "4145010605", "河池", "UNDERGRADUATE", "公办,本科,综合",
                    "校友会2025广西壮族自治区大学排名第20位（全国第441名）"},
            {"广西民族师范学院", "4145010604", "崇左", "UNDERGRADUATE", "公办,本科,师范",
                    "校友会2025广西壮族自治区大学排名第21位（全国第441名）"},
            {"桂林旅游学院", "4145011837", "桂林", "UNDERGRADUATE", "公办,本科,财经",
                    "校友会2025广西壮族自治区大学排名第22位（全国第475名）"},
            {"广西职业师范学院", "4145014684", "南宁", "UNDERGRADUATE", "公办,本科,师范",
                    "校友会2025广西壮族自治区大学排名第23位（全国第508名）"},
            {"广西科技师范学院", "4145011546", "来宾", "UNDERGRADUATE", "公办,本科,师范",
                    "校友会2025广西壮族自治区大学排名第24位（全国第508名）"},
            {"广西警察学院", "4145013520", "南宁", "UNDERGRADUATE", "公办,本科,政法",
                    "校友会2025广西壮族自治区大学排名第25位（全国第510名）"},
            {"桂林师范学院", "4145011671", "桂林", "UNDERGRADUATE", "公办,本科,师范",
                    "2025年经教育部批准设置为本科院校，校友会2025榜单暂未收录"},
            // ---- 职业本科（校友会 2025 广西职业技术大学排名）----
            {"广西城市职业大学", "4145013920", "崇左", "UNDERGRADUATE", "民办,本科,理工",
                    "校友会2025广西壮族自治区职业技术大学排名第1位（全国第18名）"},
            {"南宁职业技术大学", "4145011355", "南宁", "UNDERGRADUATE", "公办,本科,理工",
                    "校友会2025广西壮族自治区职业技术大学排名第2位（全国第21名）"},
            {"广西农业职业技术大学", "4145016205", "南宁", "UNDERGRADUATE", "公办,本科,农林",
                    "校友会2025广西壮族自治区职业技术大学排名第3位（全国第30名）"},
            {"柳州职业技术大学", "4145012104", "柳州", "UNDERGRADUATE", "公办,本科,理工",
                    "校友会2025广西壮族自治区职业技术大学排名第4位（全国第32名）"},
            // ---- 民办本科（校友会 2025 广西民办大学排名）----
            {"广西外国语学院", "4145013830", "南宁", "UNDERGRADUATE", "民办,本科,语言",
                    "校友会2025广西壮族自治区民办大学排名第1位（全国第75名）"},
            {"桂林信息科技学院", "4145013644", "桂林", "UNDERGRADUATE", "民办,本科,理工",
                    "校友会2025广西壮族自治区民办大学排名第2位（全国第76名）"},
            {"桂林学院", "4145013641", "桂林", "UNDERGRADUATE", "民办,本科,综合",
                    "校友会2025广西壮族自治区民办大学排名第3位（全国第78名）"},
            {"广西民族大学相思湖学院", "4145013640", "南宁", "UNDERGRADUATE", "民办,本科,综合",
                    "校友会2025广西壮族自治区民办大学排名第4位（全国第99名）"},
            {"南宁师范大学师园学院", "4145013642", "南宁", "UNDERGRADUATE", "民办,本科,综合",
                    "校友会2025广西壮族自治区民办大学排名第5位（全国第103名）"},
            {"北海艺术设计学院", "4145013524", "北海", "UNDERGRADUATE", "民办,本科,艺术",
                    "校友会2025广西壮族自治区民办大学排名第6位（全国第108名）"},
            {"南宁学院", "4145011549", "南宁", "UNDERGRADUATE", "民办,本科,理工",
                    "校友会2025广西壮族自治区民办大学排名第7位（全国第111名）"},
            {"广西中医药大学赛恩斯新医药学院", "4145013643", "南宁", "UNDERGRADUATE", "民办,本科,医科",
                    "校友会2025广西壮族自治区民办大学排名第7位（全国第111名）"},
            {"南宁理工学院", "4145013645", "桂林", "UNDERGRADUATE", "民办,本科,理工",
                    "校友会2025广西壮族自治区民办大学排名第9位（全国第113名）"},
            {"柳州工学院", "4145013639", "柳州", "UNDERGRADUATE", "民办,本科,理工",
                    "校友会2025广西壮族自治区民办大学排名第10位（全国第115名）"},
            {"北京航空航天大学北海学院", "4145013890", "北海", "UNDERGRADUATE", "民办,本科,综合",
                    "校友会2025榜单暂未收录"},
            // ---- 专科（校友会 2025 广西高职院校排名前 6，补足 47 所）----
            {"广西职业技术学院", "4145011773", "南宁", "JUNIOR", "公办,专科,理工",
                    "校友会2025广西壮族自治区高职院校排名第1位（全国第12名）"},
            {"广西理工职业技术学院", "4145014170", "崇左", "JUNIOR", "民办,专科,理工",
                    "校友会2025广西壮族自治区高职院校排名第2位（全国第33名）"},
            {"广西机电职业技术学院", "4145010867", "南宁", "JUNIOR", "公办,专科,理工",
                    "校友会2025广西壮族自治区高职院校排名第3位（全国第36名）"},
            {"北海职业学院", "4145013523", "北海", "JUNIOR", "公办,专科,综合",
                    "校友会2025广西壮族自治区高职院校排名第4位（全国第40名）"},
            {"广西工业职业技术学院", "4145012364", "南宁", "JUNIOR", "公办,专科,理工",
                    "校友会2025广西壮族自治区高职院校排名第5位（全国第42名）"},
            {"广西英华国际职业学院", "4145014026", "钦州", "JUNIOR", "民办,专科,综合",
                    "校友会2025广西壮族自治区高职院校排名第6位（全国第44名）"}
    };

    /** 广西地级市市中心坐标（GCJ-02，用于学校列表按距离排序，没有精确到校门不影响功能）。 */
    private static final Map<String, double[]> GX_CITY_COORDS = Map.ofEntries(
            Map.entry("南宁", new double[]{108.320004, 22.82402}),
            Map.entry("柳州", new double[]{109.428071, 24.326442}),
            Map.entry("桂林", new double[]{110.299121, 25.274215}),
            Map.entry("梧州", new double[]{111.316229, 23.472309}),
            Map.entry("北海", new double[]{109.119254, 21.473343}),
            Map.entry("防城港", new double[]{108.345751, 21.614703}),
            Map.entry("钦州", new double[]{108.624175, 21.65504}),
            Map.entry("贵港", new double[]{109.598926, 23.11153}),
            Map.entry("玉林", new double[]{110.154393, 22.63136}),
            Map.entry("百色", new double[]{106.616285, 23.897742}),
            Map.entry("贺州", new double[]{111.552056, 24.414141}),
            Map.entry("河池", new double[]{108.062105, 24.695899}),
            Map.entry("来宾", new double[]{109.229772, 23.733766}),
            Map.entry("崇左", new double[]{107.353926, 22.404108}));

    /**
     * 桂林航天工业学院虚拟教材种子（50 门课程 + 50 本教材 + 50 条绑定，幂等）：
     * 覆盖 11 个二级学院的全部 41 个专业（每专业 1 门）+ 9 门补充课；年级铺 大一/大二/大三，学期 2026-2027-1。
     * 列：课程号 | 课程名称 | 学院 | 专业 | 年级 | 绑定类型 | 教材名称 | 作者 | 出版社 | 定价。
     * ISBN 由序号生成（978799 + 6 位序号 + 合法校验位），封面复用演示图 demo/books/1..10/cover.jpg。
     */
    private static final String[][] GV_VIRTUAL_TEXTBOOKS = {
            {"VTC001", "基础工业工程", "管理学院", "工业工程", "大二", "REQUIRED",
                    "基础工业工程（第2版）", "王明远", "机械工业出版社", "48.00"},
            {"VTC002", "物流管理概论", "管理学院", "物流管理", "大一", "REQUIRED",
                    "物流管理概论", "李思琪", "高等教育出版社", "42.00"},
            {"VTC003", "物流工程导论", "管理学院", "物流工程", "大一", "REQUIRED",
                    "物流工程导论", "张博文", "机械工业出版社", "45.00"},
            {"VTC004", "大数据管理与应用导论", "管理学院", "大数据管理与应用", "大一", "REQUIRED",
                    "大数据管理与应用导论", "陈晓峰", "电子工业出版社", "52.00"},
            {"VTC005", "财务管理学", "管理学院", "财务管理", "大一", "REQUIRED",
                    "财务管理学（第2版）", "周慧敏", "高等教育出版社", "56.00"},
            {"VTC006", "人力资源管理", "管理学院", "人力资源管理", "大二", "REQUIRED",
                    "人力资源管理", "赵静怡", "高等教育出版社", "49.00"},
            {"VTC007", "旅游学概论", "航空服务与旅游管理学院", "旅游管理与服务教育", "大一", "REQUIRED",
                    "旅游学概论", "孙雅琴", "旅游教育出版社", "38.00"},
            {"VTC008", "民航概论", "航空服务与旅游管理学院", "航空服务艺术与管理", "大一", "REQUIRED",
                    "民航概论", "刘志强", "中国民航出版社", "46.00"},
            {"VTC009", "播音发声学", "航空服务与旅游管理学院", "播音与主持艺术", "大一", "REQUIRED",
                    "播音发声学", "吴梦洁", "中国传媒大学出版社", "44.00"},
            {"VTC010", "酒店管理概论", "航空服务与旅游管理学院", "酒店管理", "大一", "REQUIRED",
                    "酒店管理概论", "郑海涛", "高等教育出版社", "39.00"},
            {"VTC011", "智能制造导论", "机电工程学院", "智能制造工程", "大二", "REQUIRED",
                    "智能制造导论", "黄建平", "机械工业出版社", "54.00"},
            {"VTC012", "机电传动控制", "机电工程学院", "机械电子工程", "大二", "REQUIRED",
                    "机电传动控制（第2版）", "周立新", "机械工业出版社", "51.00"},
            {"VTC013", "材料成形技术基础", "机电工程学院", "材料成型及控制工程", "大二", "REQUIRED",
                    "材料成形技术基础", "徐文博", "机械工业出版社", "47.00"},
            {"VTC014", "机械设计基础", "机电工程学院", "机械设计制造及其自动化", "大二", "REQUIRED",
                    "机械设计基础（第3版）", "马志远", "高等教育出版社", "58.00"},
            {"VTC015", "人工智能导论", "人工智能学院", "人工智能", "大一", "REQUIRED",
                    "人工智能导论", "朱晓明", "清华大学出版社", "53.00"},
            {"VTC016", "通信原理", "人工智能学院", "通信工程", "大二", "REQUIRED",
                    "通信原理（第2版）", "胡文杰", "人民邮电出版社", "59.00"},
            {"VTC017", "信号与系统", "人工智能学院", "电子信息工程", "大二", "REQUIRED",
                    "信号与系统", "林志超", "高等教育出版社", "57.00"},
            {"VTC018", "自动控制原理", "人工智能学院", "自动化", "大二", "REQUIRED",
                    "自动控制原理", "郭文强", "科学出版社", "55.00"},
            {"VTC019", "传感器与检测技术", "人工智能学院", "测控技术与仪器", "大二", "REQUIRED",
                    "传感器与检测技术", "何明辉", "机械工业出版社", "46.00"},
            {"VTC020", "新能源汽车技术", "汽车工程学院", "新能源汽车工程", "大二", "REQUIRED",
                    "新能源汽车技术", "罗志刚", "机械工业出版社", "52.00"},
            {"VTC021", "汽车构造", "汽车工程学院", "车辆工程", "大一", "REQUIRED",
                    "汽车构造（第2版）", "谢文涛", "人民交通出版社", "61.00"},
            {"VTC022", "汽车服务工程导论", "汽车工程学院", "汽车服务工程", "大一", "REQUIRED",
                    "汽车服务工程导论", "梁志明", "机械工业出版社", "43.00"},
            {"VTC023", "传热学", "能源与建筑环境学院", "建筑环境与能源应用工程", "大二", "REQUIRED",
                    "传热学（第2版）", "潘文博", "中国建筑工业出版社", "54.00"},
            {"VTC024", "工程热力学", "能源与建筑环境学院", "能源与动力工程", "大二", "REQUIRED",
                    "工程热力学", "高志远", "高等教育出版社", "50.00"},
            {"VTC025", "工程项目管理", "能源与建筑环境学院", "工程管理", "大二", "REQUIRED",
                    "工程项目管理", "董文静", "中国建筑工业出版社", "48.00"},
            {"VTC026", "安全系统工程", "能源与建筑环境学院", "安全工程", "大三", "REQUIRED",
                    "安全系统工程", "邓志强", "煤炭工业出版社", "45.00"},
            {"VTC027", "软件工程导论", "计算机科学与工程学院", "软件工程", "大一", "REQUIRED",
                    "软件工程导论（第2版）", "张伟明", "清华大学出版社", "49.00"},
            {"VTC028", "操作系统", "计算机科学与工程学院", "计算机科学与技术", "大三", "REQUIRED",
                    "操作系统概念", "李志远", "机械工业出版社", "66.00"},
            {"VTC029", "空间信息导论", "计算机科学与工程学院", "空间信息与数字技术", "大一", "REQUIRED",
                    "空间信息导论", "王海涛", "测绘出版社", "47.00"},
            {"VTC030", "物联网技术导论", "计算机科学与工程学院", "物联网工程", "大一", "REQUIRED",
                    "物联网技术导论", "陈明杰", "电子工业出版社", "50.00"},
            {"VTC031", "商务英语阅读", "外语外贸学院", "商务英语", "大二", "REQUIRED",
                    "商务英语阅读", "林晓雯", "外语教学与研究出版社", "41.00"},
            {"VTC032", "汉语国际教育概论", "外语外贸学院", "汉语国际教育", "大一", "REQUIRED",
                    "汉语国际教育概论", "刘思远", "北京大学出版社", "44.00"},
            {"VTC033", "国际贸易实务", "外语外贸学院", "国际商务", "大一", "REQUIRED",
                    "国际贸易实务", "陈雅婷", "对外经济贸易大学出版社", "46.00"},
            {"VTC034", "数字媒体艺术概论", "传媒与艺术设计学院", "数字媒体艺术", "大一", "REQUIRED",
                    "数字媒体艺术概论", "黄晓东", "清华大学出版社", "52.00"},
            {"VTC035", "平面设计基础", "传媒与艺术设计学院", "视觉传达设计", "大一", "REQUIRED",
                    "平面设计基础", "苏文静", "人民美术出版社", "49.00"},
            {"VTC036", "产品设计方法学", "传媒与艺术设计学院", "产品设计", "大二", "REQUIRED",
                    "产品设计方法学", "何思琪", "中国轻工业出版社", "47.00"},
            {"VTC037", "数据科学导论", "理学院", "数据科学与大数据技术", "大一", "REQUIRED",
                    "数据科学导论", "杨文博", "高等教育出版社", "55.00"},
            {"VTC038", "无人机系统导论", "航空宇航学院", "无人驾驶航空器系统工程", "大一", "REQUIRED",
                    "无人机系统导论", "谭志远", "航空工业出版社", "51.00"},
            {"VTC039", "可靠性工程基础", "航空宇航学院", "飞行器质量与可靠性", "大二", "REQUIRED",
                    "可靠性工程基础", "韦文杰", "国防工业出版社", "49.00"},
            {"VTC040", "飞行器制造技术", "航空宇航学院", "飞行器制造工程", "大二", "REQUIRED",
                    "飞行器制造技术", "蒙志明", "航空工业出版社", "53.00"},
            {"VTC041", "航空发动机原理", "航空宇航学院", "飞行器动力工程", "大二", "REQUIRED",
                    "航空发动机原理", "梁文涛", "航空工业出版社", "58.00"},
            // ---- 9 门补充课（参考教材/跨年级）----
            {"VTC042", "会计学基础", "管理学院", "财务管理", "大二", "REFERENCE",
                    "会计学基础", "周晓琳", "高等教育出版社", "45.00"},
            {"VTC043", "运筹学", "管理学院", "工业工程", "大三", "REFERENCE",
                    "运筹学（第2版）", "张明华", "清华大学出版社", "52.00"},
            {"VTC044", "数据结构与算法", "计算机科学与工程学院", "软件工程", "大二", "REFERENCE",
                    "数据结构与算法", "李文博", "清华大学出版社", "59.00"},
            {"VTC045", "计算机网络", "计算机科学与工程学院", "计算机科学与技术", "大二", "REFERENCE",
                    "计算机网络（第2版）", "陈志强", "机械工业出版社", "56.00"},
            {"VTC046", "数字信号处理", "人工智能学院", "电子信息工程", "大三", "REFERENCE",
                    "数字信号处理", "黄文杰", "科学出版社", "54.00"},
            {"VTC047", "跨文化交际", "外语外贸学院", "商务英语", "大三", "REFERENCE",
                    "跨文化交际", "林思婷", "外语教学与研究出版社", "39.00"},
            {"VTC048", "摄影与摄像基础", "传媒与艺术设计学院", "数字媒体艺术", "大二", "REFERENCE",
                    "摄影与摄像基础", "何晓东", "中国摄影出版社", "48.00"},
            {"VTC049", "民航客舱服务与管理", "航空服务与旅游管理学院", "航空服务艺术与管理", "大二", "REFERENCE",
                    "民航客舱服务与管理", "刘雅婷", "中国民航出版社", "42.00"},
            {"VTC050", "工程制图", "机电工程学院", "机械设计制造及其自动化", "大一", "REFERENCE",
                    "工程制图（第2版）", "马志刚", "高等教育出版社", "46.00"}
    };

    public DataInitializer(JdbcTemplate jdbc, com.textbook.loop.config.AppProps props) {
        this.jdbc = jdbc;
        this.uploadRoot = java.nio.file.Paths.get(props.getUploadDir()).toAbsolutePath().normalize();
    }

    @Override
    @Transactional
    public void run(String... args) {
        Long count = jdbc.queryForObject("select count(*) from sys_user", Long.class);
        if (count != null && count > 0) {
            migrateUserPayAccounts();
            migrateOrderCollect();
            migrateListingBookMeta();
            migratePickupPointOwner();
            migrateV16();
            migrateRoleModel();
            migrateSchoolCatalog();
            migrateMultiSchoolDemo();
            migrateGrowthDemo();
            migrateP3Demo();
            migrateDemoAccounts();
            migrateListingMedia();
            migratePaymentPayUrl();
            migrateMerchantOwnership();
            migrateRefundRejectReason();
            migrateV14();
            migrateV15();
            migrateV16();
            seedBaseData();
            migratePlaza();
            return;
        }
        long schoolId = 1L;
        seedSchools();
        seedSchoolDirectory();

        long adminId = user("管理员", "13800000001", "ADMIN", "教务处", "计算机科学与工程学院", "软件工程", "2023",
                "行政楼 203", 100, "VERIFIED", "admin123");
        long buyerId = user("张同学", "13800000002", "STUDENT", "2023123456", "计算机科学与工程学院", "软件工程", "2023",
                "梅园 3 栋 402", 100, "VERIFIED", "123456");
        long sellerId = user("李同学", "13800000003", "MERCHANT", "2023123987", "理学院", "数据科学与大数据技术", "2024",
                "竹园 6 栋 211", 100, "VERIFIED", "123456");
        long clerkId = user("王书店", "13800000004", "CLERK", "", "后勤集团", "", "", "图书馆西门", 100, "VERIFIED", "123456");
        long leaderId = user("陈班长", "13800000005", "LEADER", "2023123111", "计算机科学与工程学院", "软件工程", "2023",
                "梅园 3 栋 301", 100, "VERIFIED", "123456");
        long operatorId = user("赵运营", "13800000006", "OPERATOR", "", "计算机科学与工程学院", "", "", "校外", 100, "VERIFIED", "123456");
        jdbc.update("update sys_user set promo_code=? where id=?", "YUN001", operatorId);
        // 教务账号：主身份 ACADEMIC + 附加身份，school_id=1 只能管本校（P1 多校隔离的前提）
        long academicId = user("钱教务", "13800000007", "ACADEMIC", "", "教务处", "", "", "行政楼 305", 100, "VERIFIED", "123456");
        jdbc.update("insert into sys_user_role (user_id, role, source) values (?,?,?)", academicId, "ACADEMIC", "SEED");
        jdbc.update("insert into biz_promotion (promoter_id, invitee_id, promo_code, source) values (?,?,?,?)",
                operatorId, buyerId, "YUN001", "CODE");
        // 进阶码只能升级为运营（商户身份改为「商户登录 + 入驻审核」获得，不再有商户进阶码）
        jdbc.update("insert into sys_upgrade_code (code, target_role, status, batch_no, issued_by, remark) "
                        + "values (?,?,?,?,?,?)",
                "OPER2026", "OPERATOR", "UNUSED", "SEED", adminId, "演示运营进阶码（学生/商户都可用）");
        jdbc.update("insert into sys_upgrade_code (code, target_role, status, batch_no, issued_by, remark) "
                        + "values (?,?,?,?,?,?)",
                "OPER8888", "OPERATOR", "UNUSED", "SEED", adminId, "演示运营进阶码（备用）");

        long mathCourse = course("MATH101", "高等数学 A（上）", "理学院", "计算机科学与工程学院", "2026-2027-1", "赵平", new BigDecimal("5.0"));
        long linearCourse = course("MATH102", "线性代数", "理学院", "计算机科学与工程学院", "2026-2027-1", "周敏", new BigDecimal("3.0"));
        long englishCourse = course("ENG101", "大学英语（一）", "外语外贸学院", "", "2026-2027-1", "Linda", new BigDecimal("4.0"));
        long dsCourse = course("CS201", "数据结构", "计算机科学与工程学院", "软件工程", "2026-2027-1", "吴强", new BigDecimal("4.0"));
        long netCourse = course("CS202", "计算机网络", "计算机科学与工程学院", "软件工程", "2026-2027-1", "孙立", new BigDecimal("3.0"));
        course("MKT301", "市场营销学", "管理学院", "工商管理", "2026-2027-1", "何芳", new BigDecimal("3.0"));

        long mathBook = book("9787040396638", "高等数学（第七版）上册", "同济大学数学系", "高等教育出版社",
                "第七版", 2014, new BigDecimal("49.80"), "专业基础");
        long linearBook = book("9787040396645", "线性代数（第六版）", "同济大学数学系", "高等教育出版社",
                "第六版", 2014, new BigDecimal("28.00"), "专业基础");
        long englishBook = book("9787513531603", "新视野大学英语 读写教程 1", "郑树棠", "外语教学与研究出版社",
                "第四版", 2020, new BigDecimal("45.90"), "公共课");
        long dsBook = book("9787302584957", "数据结构（C 语言版）", "严蔚敏 吴伟民", "清华大学出版社",
                "第二版", 2012, new BigDecimal("39.00"), "专业核心");
        long netBook = book("9787111544937", "计算机网络：自顶向下方法", "James F. Kurose", "机械工业出版社",
                "第七版", 2018, new BigDecimal("89.00"), "专业核心");
        long englishGrammar = book("9787513531993", "大学英语语法教程", "李静", "外语教学与研究出版社",
                "第三版", 2019, new BigDecimal("32.00"), "公共课");
        long probBook = book("9787040506969", "概率论与数理统计", "盛骤", "高等教育出版社",
                "第五版", 2019, new BigDecimal("36.50"), "专业基础");
        long pythonBook = book("9787115428028", "Python 编程：从入门到实践", "Eric Matthes", "人民邮电出版社",
                "第三版", 2023, new BigDecimal("79.80"), "通识");

        bind(mathCourse, mathBook, "REQUIRED", "赵平");
        bind(mathCourse, probBook, "REFERENCE", "赵平");
        bind(linearCourse, linearBook, "REQUIRED", "周敏");
        bind(englishCourse, englishBook, "REQUIRED", "Linda");
        bind(englishCourse, englishGrammar, "REFERENCE", "Linda");
        bind(dsCourse, dsBook, "REQUIRED", "吴强");
        bind(dsCourse, pythonBook, "REFERENCE", "吴强");
        bind(netCourse, netBook, "REQUIRED", "孙立");

        long point1 = pickupPoint(schoolId, "图书馆西门自提点", "图书馆西门一楼快递区", 118.7781, 32.0432,
                "09:00", "21:00", 200, clerkId);
        pickupPoint(schoolId, "三食堂门口自提点", "三食堂正门右手边货架", 118.7802, 32.0448,
                "11:00", "20:00", 120, 0);

        listing(sellerId, mathBook, mathCourse, "高等数学（第七版）上册 同济 9成新 无笔记", new BigDecimal("18.00"),
                new BigDecimal("49.80"), "LIKE_NEW", "只翻过前两章，书角有一点点压痕，内页干净无笔记，可小刀。", "竹园 6 栋", 6);
        listing(sellerId, dsBook, dsCourse, "数据结构（C 语言版）严蔚敏 8成新", new BigDecimal("15.00"),
                new BigDecimal("39.00"), "GOOD", "重点章节有荧光笔标注，不影响阅读，附赠手写笔记复印件。", "竹园 6 栋", 3);
        listing(sellerId, netBook, netCourse, "计算机网络 自顶向下方法 第七版", new BigDecimal("35.00"),
                new BigDecimal("89.00"), "LIKE_NEW", "正版机械工业，无划线，配套习题册一起送。", "竹园 6 栋", 2);
        listing(buyerId, englishBook, englishCourse, "新视野大学英语 1 第四版 含听力码", new BigDecimal("16.00"),
                new BigDecimal("45.90"), "GOOD", "听力二维码未刮开，封面有点旧，内页干净。", "梅园 3 栋", 4);
        listing(leaderId, linearBook, linearCourse, "线性代数 第六版 同济 全新未拆", new BigDecimal("14.00"),
                new BigDecimal("28.00"), "NEW", "买重了，全新未拆封，包装塑封完好。", "梅园 3 栋", 1);
        listing(buyerId, probBook, mathCourse, "概率论与数理统计 第五版 有笔记", new BigDecimal("12.00"),
                new BigDecimal("36.50"), "FAIR", "全书有较密课堂笔记，适合直接拿来复习。", "梅园 3 栋", 5);
        // 多卖家、多课程的库存，保证演示账号（同时是卖家）买走一两本后仍有他人商品可检索、可推荐
        listing(leaderId, mathBook, mathCourse, "高等数学（第七版）上册 同济 全新塑封", new BigDecimal("22.00"),
                new BigDecimal("49.80"), "NEW", "买重复了，塑封都没拆，可当面验货。", "梅园 5 栋", 2);
        listing(leaderId, pythonBook, dsCourse, "Python 编程：从入门到实践 第三版", new BigDecimal("28.00"),
                new BigDecimal("79.80"), "GOOD", "书页有少量铅笔标注，配套代码已跑通。", "梅园 5 栋", 3);
        listing(sellerId, englishGrammar, englishCourse, "大学英语语法教程 第三版", new BigDecimal("9.00"),
                new BigDecimal("32.00"), "GOOD", "做过前四单元练习，其余空白，性价比高。", "竹园 6 栋", 4);
        listing(sellerId, linearBook, linearCourse, "线性代数（第六版）同济 带习题册", new BigDecimal("10.00"),
                new BigDecimal("28.00"), "LIKE_NEW", "习题册只写了两页，书本身很新。", "竹园 6 栋", 5);
        // 套装示例：整套按一件商品出售、不拆卖单册，用于演示「套装 · 共 N 册」角标与整套价
        listing(leaderId, mathBook, mathCourse, "高等数学（第七版）上下册 套装 同济 整套出售", new BigDecimal("30.00"),
                new BigDecimal("99.60"), "LIKE_NEW", "上下册整套出售，不单卖；内页干净无笔记，两册一起打包。",
                "梅园 5 栋", 1, true, 2);

        // 多校演示：桂电、深大各有课程与在售商品，切换学校后列表不会空
        long gdComm = course(2L, "TE201", "通信原理（第 7 版）", "信息与通信学院", "通信工程", "2026-2027-1",
                "黄振国", new BigDecimal("4.0"));
        long gdCircuit = course(2L, "EE101", "电路分析基础", "信息与通信学院", "电子信息工程", "2026-2027-1",
                "梁文", new BigDecimal("3.5"));
        long szDs = course(3L, "CS301", "数据结构与算法分析", "计算机与软件学院", "软件工程", "2026-2027-1",
                "陈嘉", new BigDecimal("4.0"));
        long szEcon = course(3L, "EC101", "微观经济学", "经济学院", "金融学", "2026-2027-1", "罗敏",
                new BigDecimal("3.0"));
        bind(gdComm, netBook, "REQUIRED", "黄振国");
        bind(gdCircuit, mathBook, "REQUIRED", "梁文");
        bind(szDs, dsBook, "REQUIRED", "陈嘉");
        bind(szEcon, probBook, "REQUIRED", "罗敏");
        listing(leaderId, netBook, gdComm, "通信原理（第 7 版）樊昌信 8成新 划重点", new BigDecimal("26.00"),
                new BigDecimal("59.00"), "GOOD", "重点章节有横线，思考题做过一半，其他干净。", "桂电·公寓 12 栋", 4);
        listing(sellerId, mathBook, gdCircuit, "电路分析基础 第五版 带习题册", new BigDecimal("17.00"),
                new BigDecimal("42.00"), "LIKE_NEW", "习题册几乎全新，主教材有少量笔记。", "桂电·公寓 7 栋", 6);
        listing(buyerId, dsBook, szDs, "数据结构与算法分析 C 语言描述 9成新", new BigDecimal("29.00"),
                new BigDecimal("69.00"), "LIKE_NEW", "算法章节通读一遍，无划线，附带打印讲义。", "深大·斋区 3 栋", 3);
        listing(leaderId, probBook, szEcon, "微观经济学 第七版 高鸿业 有笔记", new BigDecimal("21.00"),
                new BigDecimal("45.00"), "GOOD", "前六章有听课笔记，适合期末复习直接背。", "深大·斋区 5 栋", 5);

        jdbc.update("insert into biz_group_buy (course_id, textbook_id, leader_id, title, target_count, unit_price, "
                        + "invite_code, current_count, deadline, status, commission_rate) values (?,?,?,?,?,?,?,?,?,?,?)",
                mathCourse, mathBook, leaderId, "高数 A（上）第七版 教材接龙", 40, new BigDecimal("20.00"),
                "JY2026", 0, LocalDateTime.now().plusDays(10), "OPEN", new BigDecimal("0.02"));

        LocalDate today = LocalDate.now();
        int[] gmv = {0, 0, 36, 52, 71, 88, 45};
        int[] orders = {0, 1, 2, 3, 4, 5, 3};
        for (int i = 0; i < 7; i++) {
            LocalDate d = today.minusDays(6 - i);
            jdbc.update("insert into stat_daily (stat_date, school_id, gmv, order_count, verify_count, listing_count, "
                            + "new_user_count, refund_count) values (?,?,?,?,?,?,?,?)",
                    d, schoolId, new BigDecimal(gmv[i]), orders[i], Math.max(0, orders[i] - 1), i + 2, i + 1, 0);
        }
        // 演示用户默认已完成实名 + 学生 + 人脸认证，否则新的交易闸门（实名 + 学生双认证）会挡住冒烟脚本。
        jdbc.update("update sys_user set id_verified=1, student_verified=1, face_verified=1, "
                + "id_no='330106199901011234', id_card_front='demo/id-front.jpg', id_card_back='demo/id-back.jpg', "
                + "student_card_cover='demo/student-cover.jpg', student_card_info='demo/student-info.jpg' "
                + "where id_no is null or id_verified=0");

        // 一个已审核通过的商户（卖家 seller001），用于演示商户端批量上下架与统计。
        jdbc.update("insert into sys_merchant (user_id, shop_name, license_url, contact, status, listing_count) "
                + "values (?,?,?,?,?,?)", 3L, "同窗书·教材小铺", "demo/license.jpg", "13800000003", "APPROVED", 0);
        jdbc.update("update sys_user set merchant_id=? where id=?", 1L, 3L);
        jdbc.update("update biz_listing set merchant_id=? where seller_id=?", 1L, 3L);
        seedGrowthDemo(buyerId, sellerId, clerkId, operatorId);
        seedP3Demo(buyerId, sellerId);
        seedDemoAccountMatrix();
        migrateV14();
        migrateV15();
        migrateV16();
        seedBaseData();
        migratePlaza();

        log.info("示例数据初始化完成：admin/13800000001 admin123；其余账号密码 123456；团长陈班长 13800000005，接龙码 JY2026");
    }

    /**
     * 学校种子（幂等）：多校演示至少 3 所，经纬度用 GCJ-02，与前端定位同一坐标系；
     * 距离排序由 SchoolService 在内存里算 Haversine，不依赖 MySQL 空间函数。
     */
    private void seedSchools() {
        insertSchoolIfAbsent("桂林航天工业学院", "4145011825", "桂林", "七星区", "广西", 110.329769, 25.286951,
                "本科二批", "UNDERGRADUATE", "公办,本科,理工", 16000);
        insertSchoolIfAbsent("桂林电子科技大学", "4145010595", "桂林", "七星区", "广西", 110.356512, 25.288073,
                "本科一批", "UNDERGRADUATE", "公办,本科,理工", 41000);
        insertSchoolIfAbsent("深圳大学", "4144010590", "深圳", "南山区", "广东", 113.935917, 22.533337,
                "本科批", "UNDERGRADUATE", "双一流", 43000);
    }

    /**
     * 广西 47 所高校种子（幂等）：按学校名或教育部学校标识码判重，已存在的老校补齐/纠正标识码，
     * 不覆盖已有学校信息（学校介绍/标签等仍由教务端维护）。
     */
    private void seedGuangxiSchools() {
        try {
            int inserted = 0;
            for (String[] s : GX_SCHOOLS) {
                String name = s[0], code = s[1], city = s[2], level = s[3], tags = s[4], rank = s[5];
                Long exists = jdbc.queryForObject(
                        "select count(*) from sys_school where name=? or code=?", Long.class, name, code);
                if (exists != null && exists > 0) {
                    // 老库里的 5 位旧代码 / 空代码统一升级成教育部学校标识码（10 位）
                    jdbc.update("update sys_school set code=? where name=? and (code is null or code='' "
                            + "or code=?)", code, name, code.substring(5));
                    continue;
                }
                double[] coord = GX_CITY_COORDS.getOrDefault(city, new double[]{108.320004, 22.82402});
                String batch = "UNDERGRADUATE".equals(level) ? "本科批" : "专科批";
                String intro = rank + "；主管部门："
                        + (tags.contains("民办") ? "广西壮族自治区教育厅" : "广西壮族自治区");
                jdbc.update("insert into sys_school (name, code, city, district, province, longitude, latitude, "
                                + "batch, level, tags, student_num, intro, status) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        name, code, city, "", "广西", BigDecimal.valueOf(coord[0]), BigDecimal.valueOf(coord[1]),
                        batch, level, tags, 0, intro, "ENABLED");
                inserted++;
            }
            if (inserted > 0) {
                log.info("v1.17 种子：广西高校 {} 所（共 {} 条名单）", inserted, GX_SCHOOLS.length);
            }
        } catch (RuntimeException e) {
            log.warn("广西高校种子跳过：{}", e.getMessage());
        }
    }

    /**
     * 桂航虚拟教材种子（幂等）：50 门课程 + 50 本教材 + 50 条绑定，覆盖 11 学院 41 专业，
     * 年级大一/大二/大三，学期 2026-2027-1；已存在的课程号/ISBN/绑定不重复插。
     */
    private void seedGuilinVirtualTextbooks() {
        try {
            Long sid = jdbc.queryForObject("select id from sys_school where name='桂林航天工业学院'", Long.class);
            if (sid == null) {
                return;
            }
            long schoolId = sid;
            int created = 0;
            for (int i = 0; i < GV_VIRTUAL_TEXTBOOKS.length; i++) {
                String[] r = GV_VIRTUAL_TEXTBOOKS[i];
                String code = r[0], courseName = r[1], college = r[2], major = r[3], gradeName = r[4],
                        bindType = r[5], bookTitle = r[6], author = r[7], publisher = r[8];
                BigDecimal price = new BigDecimal(r[9]);
                String isbn = virtualIsbn(i + 1);
                long courseId = queryCourseId(schoolId, code);
                if (courseId <= 0) {
                    long collegeId = resolveDirectoryId("sys_school_college", schoolId, college);
                    long majorId = resolveDirectoryId("sys_school_major", schoolId, major);
                    jdbc.update("insert into sys_course (school_id, code, name, college, college_id, major, "
                                    + "major_id, term, teacher, credit, status) values (?,?,?,?,?,?,?,?,?,?,?)",
                            schoolId, code, courseName, college, collegeId, major, majorId, "2026-2027-1",
                            "课程组", new BigDecimal("2.0"), "ENABLED");
                    courseId = queryCourseId(schoolId, code);
                }
                long textbookId = textbookId(isbn);
                if (textbookId <= 0) {
                    String cover = "demo/books/" + ((i % 10) + 1) + "/cover.jpg";
                    jdbc.update("insert into sys_textbook (isbn13, title, author, publisher, edition, publish_year, "
                                    + "price, cover_url, category, status) values (?,?,?,?,?,?,?,?,?,?)",
                            isbn, bookTitle, author, publisher, "第" + (1 + i % 3) + "版", 2024, price, cover,
                            "专业课教材", "ENABLED");
                    textbookId = textbookId(isbn);
                }
                Long bindExists = jdbc.queryForObject("select count(*) from sys_course_textbook "
                        + "where course_id=? and textbook_id=?", Long.class, courseId, textbookId);
                if (bindExists == null || bindExists == 0) {
                    jdbc.update("insert into sys_course_textbook (course_id, textbook_id, bind_type, teacher, "
                                    + "semester, source) values (?,?,?,?,?,?)",
                            courseId, textbookId, bindType, "课程组", "2026-2027-1", "MANUAL");
                    created++;
                } else {
                    jdbc.update("update sys_course_textbook set deleted=0 where course_id=? and textbook_id=?",
                            courseId, textbookId);
                }
                Long gradeCount = jdbc.queryForObject("select count(*) from sys_course_grade where course_id=?",
                        Long.class, courseId);
                if (gradeCount == null || gradeCount == 0) {
                    List<Long> gradeIds = jdbc.queryForList(
                            "select id from sys_grade where school_id=0 and name=? and deleted=0 order by id limit 1",
                            Long.class, gradeName);
                    if (!gradeIds.isEmpty()) {
                        jdbc.update("insert into sys_course_grade (course_id, grade_id) values (?,?)",
                                courseId, gradeIds.get(0));
                    }
                }
            }
            if (created > 0) {
                log.info("v1.17 种子：桂林航天工业学院虚拟教材绑定 {} 条（名单 {} 条）",
                        created, GV_VIRTUAL_TEXTBOOKS.length);
            }
        } catch (RuntimeException e) {
            log.warn("桂航虚拟教材种子跳过：{}", e.getMessage());
        }
    }

    private long queryCourseId(long schoolId, String code) {
        List<Long> ids = jdbc.queryForList(
                "select id from sys_course where school_id=? and code=? and deleted=0 order by id limit 1",
                Long.class, schoolId, code);
        return ids.isEmpty() ? 0L : ids.get(0);
    }

    /**
     * 给演示账号「同学4083」（手机 18077634083）补一批在售教材商品（幂等）：
     * 覆盖桂航 50 本虚拟教材，每本 4 件（4 种成色/价格），共 200 条；已存在的不重复插。
     */
    private void seedAccount4083Listings() {
        try {
            List<Long> sellers = jdbc.queryForList(
                    "select id from sys_user where phone=? and deleted=0 order by id limit 1",
                    Long.class, "18077634083");
            if (sellers.isEmpty()) {
                return;
            }
            long sellerId = sellers.get(0);
            long schoolId = 1L;
            String[] conditions = {"LIKE_NEW", "GOOD", "GOOD", "FAIR"};
            String[] conditionNames = {"九成新", "八成新", "八成新", "七成新"};
            String[] descs = {
                    "教材正版，只翻过前面几章，内页干净无笔记，可当面验货，校内自提。",
                    "重点章节有少量荧光笔标注，不影响阅读，附赠手写复习提纲。",
                    "书角有轻微磨损，内页完整，适合本学期课程使用。",
                    "有较密的课堂笔记，适合直接拿来复习，支持校内自提。"
            };
            BigDecimal[] factors = {
                    new BigDecimal("0.55"), new BigDecimal("0.45"),
                    new BigDecimal("0.62"), new BigDecimal("0.35")
            };
            int created = 0;
            LocalDateTime now = LocalDateTime.now();
            for (int i = 0; i < GV_VIRTUAL_TEXTBOOKS.length; i++) {
                String[] r = GV_VIRTUAL_TEXTBOOKS[i];
                String code = r[0], bookTitle = r[6];
                long courseId = queryCourseId(schoolId, code);
                long textbookId = textbookId(virtualIsbn(i + 1));
                if (courseId <= 0 || textbookId <= 0) {
                    continue;
                }
                List<BigDecimal> prices = jdbc.queryForList(
                        "select price from sys_textbook where id=?", BigDecimal.class, textbookId);
                BigDecimal original = prices.isEmpty() || prices.get(0) == null
                        ? new BigDecimal("45.00") : prices.get(0);
                Long exists = jdbc.queryForObject(
                        "select count(*) from biz_listing where seller_id=? and course_id=? "
                                + "and textbook_id=? and deleted=0",
                        Long.class, sellerId, courseId, textbookId);
                int have = exists == null ? 0 : exists.intValue();
                for (int copy = have; copy < conditions.length; copy++) {
                    int seq = ++listingSeq;
                    String[] images = demoImages(seq);
                    BigDecimal price = original.multiply(factors[copy]).setScale(2, java.math.RoundingMode.HALF_UP);
                    if (price.compareTo(new BigDecimal("1.00")) < 0) {
                        price = new BigDecimal("1.00");
                    }
                    String title = bookTitle + "（" + conditionNames[copy] + "）";
                    LocalDateTime pickupTime = now.plusDays(copy + 1).withHour(10).withMinute(0)
                            .withSecond(0).withNano(0);
                    LocalDateTime publishedAt = now.minusHours((long) (i + copy * 3 + 1));
                    jdbc.update("insert into biz_listing (seller_id, school_id, textbook_id, course_id, title, price, "
                                    + "original_price, condition_level, description, cover_url, image_count, is_set, "
                                    + "volume_count, dorm, pickup_place, pickup_time, status, view_count, favorite_count, "
                                    + "published_at) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                            sellerId, schoolId, textbookId, courseId, title, price, original,
                            conditions[copy], descs[copy], images[0], images.length, 0, 1,
                            "桂航·图书馆东门自提点", "图书馆东门一楼大厅自提点（桂航）", pickupTime,
                            "ON_SALE", 5 + (i + copy * 7) % 60, (i + copy) % 6, publishedAt);
                    Long listingId = jdbc.queryForObject("select max(id) from biz_listing", Long.class);
                    for (int p = 0; p < images.length; p++) {
                        jdbc.update("insert into biz_listing_image (listing_id, url, md5, sort_no) values (?,?,?,?)",
                                listingId, images[p], "md5-" + listingId + "-" + p, p);
                    }
                    jdbc.update("insert into biz_track_event (user_id, session_id, event, ref_type, ref_id, page) "
                                    + "values (?,?,?,?,?,?)",
                            sellerId, "seed", "PUBLISH", "LISTING", listingId, "/pages/publish/index");
                    created++;
                }
            }
            if (created > 0) {
                log.info("v1.18 种子：同学4083 在售教材商品 {} 条（目标 {} 条）",
                        created, GV_VIRTUAL_TEXTBOOKS.length * 4);
            }
        } catch (RuntimeException e) {
            log.warn("同学4083 教材商品种子跳过：{}", e.getMessage());
        }
    }

    /** 生成合法的 13 位虚拟 ISBN：978799 + 6 位序号 + EAN-13 校验位。 */
    private static String virtualIsbn(int seq) {
        String base = String.format("978799%06d", seq);
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int d = base.charAt(i) - '0';
            sum += (i % 2 == 0 ? 1 : 3) * d;
        }
        int check = (10 - sum % 10) % 10;
        return base + check;
    }

    private void insertSchoolIfAbsent(String name, String code, String city, String district, String province,
                                      double lng, double lat, String batch, String level, String tags,
                                      int studentNum) {
        Long count = jdbc.queryForObject("select count(*) from sys_school where name=?", Long.class, name);
        if (count != null && count > 0) {
            return;
        }
        jdbc.update("insert into sys_school (name, code, city, district, province, longitude, latitude, batch, "
                        + "level, tags, student_num, status) values (?,?,?,?,?,?,?,?,?,?,?,?)",
                name, code, city, district, province, new BigDecimal(lng), new BigDecimal(lat), batch, level, tags,
                studentNum, "ENABLED");
    }

    /** 院系专业种子（幂等）：桂林航天工业学院用 SchoolCatalog 的 11 院 41 专业，另两校只给演示用的子集。 */
    private void seedSchoolDirectory() {
        seedColleges(schoolId("桂林航天工业学院"), SchoolCatalog.COLLEGES);
        seedColleges(schoolId("桂林电子科技大学"), List.of(
                new SchoolCatalog.College("计算机与信息安全学院", List.of("计算机科学与技术", "软件工程", "信息安全")),
                new SchoolCatalog.College("信息与通信学院", List.of("通信工程", "电子信息工程")),
                new SchoolCatalog.College("商学院", List.of("会计学", "市场营销"))));
        seedColleges(schoolId("深圳大学"), List.of(
                new SchoolCatalog.College("计算机与软件学院", List.of("软件工程", "计算机科学与技术")),
                new SchoolCatalog.College("经济学院", List.of("金融学", "国际经济与贸易")),
                new SchoolCatalog.College("管理学院", List.of("工商管理", "市场营销"))));
    }

    private long schoolId(String name) {
        return jdbc.queryForObject("select id from sys_school where name=?", Long.class, name);
    }

    private void seedColleges(long schoolId, List<SchoolCatalog.College> colleges) {
        Long count = jdbc.queryForObject("select count(*) from sys_school_college where school_id=?", Long.class,
                schoolId);
        if (count != null && count > 0) {
            return;
        }
        int sortNo = 0;
        for (SchoolCatalog.College college : colleges) {
            String collegeCode = String.format("%02d", sortNo + 1);
            jdbc.update("insert into sys_school_college (school_id, name, code, sort_no) values (?,?,?,?)",
                    schoolId, college.name(), collegeCode, sortNo++);
            long collegeId = jdbc.queryForObject(
                    "select id from sys_school_college where school_id=? and name=? order by id desc limit 1",
                    Long.class, schoolId, college.name());
            int majorSort = 0;
            for (String major : college.majors()) {
                jdbc.update("insert into sys_school_major (school_id, college_id, name, code, sort_no) "
                                + "values (?,?,?,?,?)",
                        schoolId, collegeId, major, MAJOR_CODES.getOrDefault(major, ""), majorSort++);
            }
        }
    }

    /**
     * 角色模型迁移（幂等）：老库里"有店铺但主身份还是学生"的账号升级为商户主身份，
     * 未使用的商户进阶码作废——商户身份现在只来自「商户登录 + 入驻审核」。
     */
    private void migrateRoleModel() {
        try {
            int merchants = jdbc.update("update sys_user set role='MERCHANT' "
                    + "where merchant_id > 0 and role in ('STUDENT','LEADER')");
            int codes = jdbc.update("update sys_upgrade_code set status='REVOKED', remark='商户进阶码已停用' "
                    + "where target_role='MERCHANT' and status='UNUSED'");
            if (merchants > 0 || codes > 0) {
                log.info("角色模型迁移：商户主身份升级 {} 个账号，作废商户进阶码 {} 个", merchants, codes);
            }
        } catch (RuntimeException e) {
            log.warn("角色模型迁移跳过：{}", e.getMessage());
        }
    }

    /**
     * 学校字典迁移（幂等）：把早期演示数据的虚构学校/学院名换成桂林航天工业学院的真实名称，
     * 并把「2023级」这类带单位的年级统一成四位年份（页面展示时再补「级」）。
     */
    private void migrateSchoolCatalog() {
        try {
            int school = jdbc.update("update sys_school set name='桂林航天工业学院', city='桂林', province='广西' "
                    + "where id=1 and name in ('南江理工大学','桂林航天工业学院')");
            int users = 0;
            users += jdbc.update("update sys_user set college='计算机科学与工程学院' where college='计算机学院'");
            users += jdbc.update("update sys_user set college='外语外贸学院' where college='外国语学院'");
            users += jdbc.update("update sys_user set college='管理学院' where college='商学院'");
            users += jdbc.update("update sys_user set college='理学院' where college='数学学院'");
            users += jdbc.update("update sys_user set grade=replace(grade,'级','') where grade like '%级'");
            int courses = jdbc.update("update sys_course set college='计算机科学与工程学院' where college='计算机学院'");
            courses += jdbc.update("update sys_course set college='外语外贸学院' where college='外国语学院'");
            courses += jdbc.update("update sys_course set college='管理学院' where college='商学院'");
            courses += jdbc.update("update sys_course set college='理学院' where college='数学学院'");
            // P1 多校：补经纬度/区县/批次等新列，补齐另两所学校与院系字典，回填商品 school_id
            int multi = jdbc.update("update sys_school set district='七星区', longitude=110.329769, "
                    + "latitude=25.286951, batch='本科二批', level='UNDERGRADUATE' "
                    + "where id=1 and (latitude=0 or latitude is null or district='')");
            seedSchools();
            seedSchoolDirectory();
            int listings = jdbc.update("update biz_listing set school_id = coalesce("
                    + "(select c.school_id from sys_course c where c.id = biz_listing.course_id), 1) "
                    + "where school_id = 0");
            if (school > 0 || users > 0 || courses > 0 || multi > 0 || listings > 0) {
                log.info("学校字典迁移：学校 {} 处，用户学院/年级 {} 处，课程 {} 处，多校 {} 处，商品回填 {} 处",
                        school, users, courses, multi, listings);
            }
        } catch (RuntimeException e) {
            log.warn("学校字典迁移跳过：{}", e.getMessage());
        }
    }
    /**
     * 多校演示数据补种（幂等）：老库（线上）已有用户与商品，不会走 fresh 种子，
     * 这里补「教务账号 + 桂电/深大两校的课程与在售商品」，保证切换学校后不是空列表。
     */
    private void migrateMultiSchoolDemo() {
        try {
            long academicId = ensureAcademicAccount();
            long netBook = textbookId("9787111544937");
            long mathBook = textbookId("9787040396638");
            long dsBook = textbookId("9787302584957");
            long probBook = textbookId("9787040506969");
            long seller = userId("13800000003");
            long buyer = userId("13800000002");
            long leader = userId("13800000005");
            if (netBook == 0 || mathBook == 0 || seller == 0) {
                log.warn("多校演示补种跳过：教材或演示账号缺失（textbook={}，seller={}）", netBook, seller);
                return;
            }
            int added = 0;
            if (courseCount(2L) == 0) {
                long gdComm = course(2L, "TE201", "通信原理（第 7 版）", "信息与通信学院", "通信工程",
                        "2026-2027-1", "黄振国", new BigDecimal("4.0"));
                long gdCircuit = course(2L, "EE101", "电路分析基础", "信息与通信学院", "电子信息工程",
                        "2026-2027-1", "梁文", new BigDecimal("3.5"));
                bind(gdComm, netBook, "REQUIRED", "黄振国");
                bind(gdCircuit, mathBook, "REQUIRED", "梁文");
                listing(leader, netBook, gdComm, "通信原理（第 7 版）樊昌信 8成新 划重点", new BigDecimal("26.00"),
                        new BigDecimal("59.00"), "GOOD", "重点章节有横线，思考题做过一半，其他干净。", "桂电·公寓 12 栋", 4);
                listing(seller, mathBook, gdCircuit, "电路分析基础 第五版 带习题册", new BigDecimal("17.00"),
                        new BigDecimal("42.00"), "LIKE_NEW", "习题册几乎全新，主教材有少量笔记。", "桂电·公寓 7 栋", 6);
                added += 2;
            }
            if (courseCount(3L) == 0) {
                long szDs = course(3L, "CS301", "数据结构与算法分析", "计算机与软件学院", "软件工程",
                        "2026-2027-1", "陈嘉", new BigDecimal("4.0"));
                long szEcon = course(3L, "EC101", "微观经济学", "经济学院", "金融学", "2026-2027-1", "罗敏",
                        new BigDecimal("3.0"));
                bind(szDs, dsBook, "REQUIRED", "陈嘉");
                bind(szEcon, probBook, "REQUIRED", "罗敏");
                listing(buyer, dsBook, szDs, "数据结构与算法分析 C 语言描述 9成新", new BigDecimal("29.00"),
                        new BigDecimal("69.00"), "LIKE_NEW", "算法章节通读一遍，无划线，附带打印讲义。", "深大·斋区 3 栋", 3);
                listing(leader, probBook, szEcon, "微观经济学 第七版 高鸿业 有笔记", new BigDecimal("21.00"),
                        new BigDecimal("45.00"), "GOOD", "课堂笔记集中在后半本，重点已标，适合期末。", "深大·斋区 5 栋", 2);
                added += 2;
            }
            if (added > 0) {
                log.info("多校演示补种：教务账号 {}，新增外校在售商品 {} 条", academicId, added);
            }
        } catch (RuntimeException e) {
            log.warn("多校演示补种跳过：{}", e.getMessage());
        }
    }

    /** 增长与变现演示（幂等）：两级分销关系、钱包余额、待打款提现、商户会员、推广手记。 */
    private void migrateGrowthDemo() {
        seedGrowthDemo(userId("13800000002"), userId("13800000003"), userId("13800000004"), userId("13800000006"));
    }

    private void migrateP3Demo() {
        seedP3Demo(userId("13800000002"), userId("13800000003"));
    }

    private void seedGrowthDemo(long buyerId, long sellerId, long clerkId, long operatorId) {
        if (buyerId == 0 || sellerId == 0) {
            return;
        }
        Long refs = jdbc.queryForObject("select count(*) from biz_referral", Long.class);
        if (refs == null || refs == 0) {
            jdbc.update("update sys_user set referral_code='LIXUE01' where id=? and (referral_code is null or referral_code='')",
                    sellerId);
            if (clerkId > 0) {
                jdbc.update("update sys_user set referral_code='CLERK01' where id=? and (referral_code is null or referral_code='')",
                        clerkId);
                jdbc.update("insert into biz_referral (inviter_id, invitee_id, code) values (?,?,?)", clerkId, sellerId,
                        "CLERK01");
            }
            jdbc.update("insert into biz_referral (inviter_id, invitee_id, code) values (?,?,?)", sellerId, buyerId,
                    "LIXUE01");
        }
        Long wallets = jdbc.queryForObject("select count(*) from biz_wallet where user_id=?", Long.class, sellerId);
        if (wallets == null || wallets == 0) {
            jdbc.update("insert into biz_wallet (user_id, balance, frozen) values (?,?,?)", sellerId,
                    new BigDecimal("45.00"), new BigDecimal("20.00"));
            jdbc.update("insert into biz_wallet_flow (user_id, type, amount, balance_after, ref_type, ref_id, remark) "
                            + "values (?,?,?,?,?,?,?)", sellerId, "DISTRIBUTION", new BigDecimal("65.00"),
                    new BigDecimal("65.00"), "DEMO", 0, "演示：分销收益入账");
            jdbc.update("insert into biz_wallet_flow (user_id, type, amount, balance_after, ref_type, ref_id, remark) "
                            + "values (?,?,?,?,?,?,?)", sellerId, "WITHDRAW_APPLY", new BigDecimal("-20.00"),
                    new BigDecimal("45.00"), "DEMO", 0, "演示：提现申请冻结");
            jdbc.update("insert into biz_withdraw (withdraw_no, user_id, amount, account_type, account_name, account_no, "
                            + "status, remark) values (?,?,?,?,?,?,?,?)", "WD-DEMO-001", sellerId,
                    new BigDecimal("20.00"), "ALIPAY", "李同学", "lixue@example.com", "PENDING", "演示：待打款");
        }
        Long memberships = jdbc.queryForObject("select count(*) from biz_merchant_membership", Long.class);
        if (memberships == null || memberships == 0) {
            jdbc.update("insert into biz_merchant_membership (merchant_id, user_id, level, months, amount, free_quota, "
                            + "used_quota, start_at, expire_at, status, pay_no) values (?,?,?,?,?,?,?,?,?,?,?)",
                    1L, sellerId, "PRO", 12, new BigDecimal("98.00"), 100, 6,
                    LocalDateTime.now().minusDays(20), LocalDateTime.now().plusDays(345), "ACTIVE", "MOCK-DEMO-001");
        }
        Long notes = jdbc.queryForObject("select count(*) from biz_promo_note", Long.class);
        if ((notes == null || notes == 0) && operatorId > 0) {
            jdbc.update("insert into biz_promo_note (operator_id, title, content, cover_url, status) values (?,?,?,?,?)",
                    operatorId, "开学季收书攻略：大三学长教你回血",
                    "先按课程整理教材，再对照收书需求出价；成套的书别拆卖，七张照片拍全更好成交。", "", "APPROVED");
            jdbc.update("insert into biz_promo_note (operator_id, title, content, cover_url, status) values (?,?,?,?,?)",
                    operatorId, "校园推广周报（待审核）", "本周新增注册 12 人，成交 3 单，下周计划在图书馆门口做地推。", "",
                    "PENDING");
        }
    }

    /** P3 演示数据：求购 + 应征、加急置顶、内容审核、封禁账号（全部按表内是否已有数据幂等）。 */
    private void seedP3Demo(long buyerId, long sellerId) {
        if (buyerId == 0 || sellerId == 0) {
            return;
        }
        Long wants = jdbc.queryForObject("select count(*) from biz_want_demand", Long.class);
        if (wants == null || wants == 0) {
            jdbc.update("insert into biz_want_demand (buyer_id, school_id, textbook_id, title, price_min, price_max, "
                            + "quantity, status, note) values (?,?,?,?,?,?,?,?,?)",
                    buyerId, 1L, 0L, "数据结构与算法分析（第 2 版）", new BigDecimal("10.00"),
                    new BigDecimal("25.00"), 2, "OPEN", "需无笔记、带光盘优先，桂航校内面交");
            long demandId = jdbc.queryForObject("select id from biz_want_demand order by id desc limit 1", Long.class);
            jdbc.update("insert into biz_want_reply (demand_id, seller_id, price, message, status) values (?,?,?,?,?)",
                    demandId, sellerId, new BigDecimal("18.00"), "9 成新，无笔记，可约图书馆门口", "PENDING");
        }
        Long boosts = jdbc.queryForObject("select count(*) from biz_listing_boost", Long.class);
        if (boosts == null || boosts == 0) {
            Long listingId = jdbc.queryForObject("select id from biz_listing where seller_id=? and status='ON_SALE' "
                    + "order by id limit 1", Long.class, sellerId);
            if (listingId != null) {
                LocalDateTime until = LocalDateTime.now().plusDays(3);
                jdbc.update("update biz_listing set boost_until=? where id=?", until, listingId);
                jdbc.update("insert into biz_listing_boost (listing_id, seller_id, days, amount, pay_no, status, "
                                + "start_at, expire_at) values (?,?,?,?,?,?,?,?)",
                        listingId, sellerId, 3, new BigDecimal("5.00"), "MOCK-BOOST-001", "ACTIVE",
                        LocalDateTime.now(), until);
            }
        }
        Long audits = jdbc.queryForObject("select count(*) from sys_content_audit", Long.class);
        if (audits == null || audits == 0) {
            jdbc.update("insert into sys_content_audit (biz_type, biz_id, user_id, content, risk_level, reason, status) "
                            + "values (?,?,?,?,?,?,?)",
                    "LISTING", 0L, sellerId, "商品描述：可加微信付款，脱离平台更便宜", "MID",
                    "疑似风险词：加微信付款、脱离平台", "REVIEW");
            jdbc.update("insert into sys_content_audit (biz_type, biz_id, user_id, content, risk_level, reason, status) "
                            + "values (?,?,?,?,?,?,?)",
                    "LISTING", 0L, buyerId, "教材 8 成新，有少量笔记，可当面验货", "LOW", "", "PASS");
        }
        Long bans = jdbc.queryForObject("select count(*) from sys_user_ban", Long.class);
        if (bans == null || bans == 0) {
            Long exists = jdbc.queryForObject("select count(*) from sys_user where phone='13800000008'", Long.class);
            if (exists == null || exists == 0) {
                jdbc.update("insert into sys_user (nickname, phone, real_name, student_no, school_id, college, major, "
                                + "grade, dorm, credit_score, role, verify_state, status, avatar) "
                                + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        "封禁演示", "13800000008", "封禁演示", "", 1L, "计算机学院", "软件工程", "2023级", "",
                        60, "STUDENT", "NONE", "FROZEN", "");
                long bannedId = jdbc.queryForObject("select id from sys_user where phone='13800000008'", Long.class);
                jdbc.update("insert into sys_user_ban (user_id, operator_id, reason, days, start_at, end_at, status) "
                                + "values (?,?,?,?,?,?,?)",
                        bannedId, 0L, "多次发布违规信息（演示）", 7, LocalDateTime.now(),
                        LocalDateTime.now().plusDays(7), "ACTIVE");
            }
        }
    }


    /** 演示账号矩阵（幂等）：学生 / 商家 / 运营商 / 教务各 5 个，密码统一 123456。 */
    private void migrateDemoAccounts() {
        try {
            seedDemoAccountMatrix();
        } catch (RuntimeException e) {
            log.warn("演示账号矩阵补种跳过：{}", e.getMessage());
        }
    }

    /**
     * 演示账号矩阵（幂等）：普通买卖家 / 商家 / 运营商 / 教务各 5 个，密码统一 {@code 123456}。
     *
     * <p>手机号前缀即角色，答辩时随口报一个就能登录：</p>
     * <ul>
     *   <li>{@code 135} 普通买卖家（学生，实名 + 学生双认证，可直接下单与发布）</li>
     *   <li>{@code 136} 商家（「商户登录」入口，落库时同时建好已审核店铺，登录即进商户工作台）</li>
     *   <li>{@code 137} 运营商（各自带推广码 YUN101~YUN105，用于推广业绩与提成演示）</li>
     *   <li>{@code 134} 教务（绑定桂林航天工业学院，只能看本校数据）</li>
     * </ul>
     *
     * <p>已存在的手机号整条跳过，不会覆盖演示过程中改过的资料或密码。</p>
     */
    private void seedDemoAccountMatrix() {
        int created = 0;

        // 135：普通买卖家（学生）。年级统一 2023，宿舍只是展示用的门牌
        String[][] students = {
                {"13500000001", "林小满", "2023011001", "梅园 2 栋 301"},
                {"13500000002", "周子航", "2023011002", "梅园 4 栋 108"},
                {"13500000003", "吴佳怡", "2023011003", "竹园 1 栋 502"},
                {"13500000004", "郑昊然", "2023011004", "竹园 3 栋 207"},
                {"13500000005", "何雨桐", "2023011005", "桂园 5 栋 402"},
        };
        for (int i = 0; i < students.length; i++) {
            String[] s = students[i];
            long id = demoAccount(s[0], s[1], "STUDENT", s[2], "计算机科学与工程学院", "软件工程", "2023",
                    s[3], demoIdNo(i + 1));
            if (id > 0) {
                created++;
            }
        }

        // 136：商家。账号落库时一并建「已审核」店铺，否则商户工作台会提示先入驻
        String[][] merchants = {
                {"13600000001", "陈志远", "学海书店"},
                {"13600000002", "刘敏", "知行书屋"},
                {"13600000003", "黄启明", "砚山书社"},
                {"13600000004", "徐蕾", "旧书坊"},
                {"13600000005", "罗建", "南苑教材"},
        };
        for (int i = 0; i < merchants.length; i++) {
            String[] m = merchants[i];
            long id = demoAccount(m[0], m[1], "MERCHANT", "", "", "", "", "校外 · " + m[2], demoIdNo(11 + i));
            if (id > 0) {
                demoMerchant(id, m[2], m[0]);
                created++;
            }
        }

        // 137：运营商，一人一个推广码（YUN101~YUN105），用来演示下线业绩与提成归属
        String[][] operators = {
                {"13700000001", "苏晴"},
                {"13700000002", "韩磊"},
                {"13700000003", "蒋雯"},
                {"13700000004", "邓超"},
                {"13700000005", "曹阳"},
        };
        for (int i = 0; i < operators.length; i++) {
            String[] o = operators[i];
            long id = demoAccount(o[0], o[1], "OPERATOR", "", "", "", "", "校外", demoIdNo(21 + i));
            if (id > 0) {
                jdbc.update("update sys_user set promo_code=? where id=? and (promo_code is null or promo_code='')",
                        "YUN10" + (i + 1), id);
                created++;
            }
        }

        // 134：教务。主身份 ACADEMIC + sys_user_role 附加身份，school_id=1 只能管本校
        String[][] academics = {
                {"13400000001", "陈静"},
                {"13400000002", "杨帆"},
                {"13400000003", "许敏"},
                {"13400000004", "高远"},
                {"13400000005", "潘颖"},
        };
        for (int i = 0; i < academics.length; i++) {
            String[] a = academics[i];
            long id = demoAccount(a[0], a[1], "ACADEMIC", "", "教务处", "", "", "行政楼 30" + (i + 2),
                    demoIdNo(31 + i));
            if (id > 0) {
                jdbc.update("insert into sys_user_role (user_id, role, source) values (?,?,?)",
                        id, "ACADEMIC", "SEED");
                created++;
            }
        }

        if (created > 0) {
            log.info("演示账号矩阵：新增 {} 个（135 买卖家 / 136 商家 / 137 运营 / 134 教务，密码 123456）", created);
        }
    }

    /**
     * 建一个演示账号：实名 + 人脸默认通过，学生类账号再给学生认证，避免演示时被交易闸门挡住。
     * 手机号已存在则直接返回 0（不覆盖现有资料/密码）。
     */
    private long demoAccount(String phone, String name, String role, String studentNo, String college, String major,
                             String grade, String dorm, String idNo) {
        if (userId(phone) > 0) {
            return 0;
        }
        boolean student = "STUDENT".equals(role) || "LEADER".equals(role);
        jdbc.update("insert into sys_user (nickname, phone, real_name, student_no, school_id, college, major, grade, "
                        + "dorm, id_no, id_verified, face_verified, student_verified, id_card_front, id_card_back, "
                        + "student_card_cover, student_card_info, credit_score, role, verify_state, status, avatar) "
                        + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                name, phone, name, studentNo, 1L, college, major, grade, dorm, idNo, 1, 1, student ? 1 : 0,
                "demo/id-front.jpg", "demo/id-back.jpg", student ? "demo/student-cover.jpg" : "",
                student ? "demo/student-info.jpg" : "", 100, role, "VERIFIED", "NORMAL", "");
        long id = userId(phone);
        jdbc.update("insert into user_auth (user_id, auth_type, identifier, credential, verified) values (?,?,?,?,?)",
                id, "PASSWORD", phone, encoder.encode("123456"), 1);
        return id;
    }

    /** 商家账号配套的店铺：直接置 APPROVED，登录后不用再走一遍入驻审核。 */
    private void demoMerchant(long userId, String shopName, String phone) {
        Long exists = jdbc.queryForObject("select count(*) from sys_merchant where user_id=?", Long.class, userId);
        if (exists != null && exists > 0) {
            return;
        }
        jdbc.update("insert into sys_merchant (user_id, shop_name, license_url, contact, status, approved_by, "
                        + "approved_at) values (?,?,?,?,?,?,?)",
                userId, shopName, "demo/license.jpg", phone, "APPROVED", 1L, LocalDateTime.now());
        long merchantId = jdbc.queryForObject("select id from sys_merchant where user_id=? order by id desc limit 1",
                Long.class, userId);
        jdbc.update("update sys_user set merchant_id=? where id=?", merchantId, userId);
    }

    /** 演示身份证号：18 位，前 14 位固定、后 4 位按账号序号错开，避免看起来是同一个人的证件。 */
    private static String demoIdNo(int seq) {
        return "33010619990101" + String.format("%04d", 5000 + seq);
    }

    /** 教务账号（幂等）：主身份 ACADEMIC + 附加身份，绑定学校 1。 */
    private long ensureAcademicAccount() {
        Long exists = jdbc.queryForObject("select count(*) from sys_user where phone=?", Long.class, "13800000007");
        if (exists == null || exists == 0) {
            jdbc.update("insert into sys_user (nickname, phone, real_name, student_no, school_id, college, major, "
                            + "grade, dorm, credit_score, role, verify_state, status, avatar) "
                            + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    "钱教务", "13800000007", "钱教务", "", 1L, "教务处", "", "", "行政楼 305", 100, "ACADEMIC",
                    "VERIFIED", "NORMAL", "");
            long userId = jdbc.queryForObject("select id from sys_user where phone=?", Long.class, "13800000007");
            jdbc.update("insert into user_auth (user_id, auth_type, identifier, credential, verified) values (?,?,?,?,?)",
                    userId, "PASSWORD", "13800000007", encoder.encode("123456"), 1);
        }
        long academicId = jdbc.queryForObject("select id from sys_user where phone=?", Long.class, "13800000007");
        Long roles = jdbc.queryForObject("select count(*) from sys_user_role where user_id=? and role='ACADEMIC'",
                Long.class, academicId);
        if (roles == null || roles == 0) {
            jdbc.update("insert into sys_user_role (user_id, role, source) values (?,?,?)", academicId, "ACADEMIC",
                    "SEED");
        }
        return academicId;
    }

    private long userId(String phone) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where phone=?", Long.class, phone);
        return ids.isEmpty() ? 0 : ids.get(0);
    }

    private long textbookId(String isbn13) {
        List<Long> ids = jdbc.queryForList("select id from sys_textbook where isbn13=?", Long.class, isbn13);
        return ids.isEmpty() ? 0 : ids.get(0);
    }

    private long courseCount(long schoolId) {
        Long n = jdbc.queryForObject("select count(*) from sys_course where school_id=?", Long.class, schoolId);
        return n == null ? 0 : n;
    }

    private long user(String nickname, String phone, String role, String studentNo, String college, String major,
                      String grade, String dorm, int credit, String verifyState, String password) {
        jdbc.update("insert into sys_user (nickname, phone, real_name, student_no, school_id, college, major, grade, "
                        + "dorm, credit_score, role, verify_state, status, avatar) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                nickname, phone, nickname, studentNo, 1L, college, major, grade, dorm, credit, role, verifyState,
                "NORMAL", "");
        long userId = jdbc.queryForObject("select id from sys_user where phone = ?", Long.class, phone);
        jdbc.update("insert into user_auth (user_id, auth_type, identifier, credential, verified) values (?,?,?,?,?)",
                userId, "PASSWORD", phone, encoder.encode(password), 1);
        return userId;
    }

    private long course(String code, String name, String college, String major, String term, String teacher,
                        BigDecimal credit) {
        return course(1L, code, name, college, major, term, teacher, credit);
    }

    /** 多校种子：课程挂在指定学校下，前端切换学校后课程/教材/商品才有内容 */
    private long course(long schoolId, String code, String name, String college, String major, String term,
                        String teacher, BigDecimal credit) {
        long collegeId = resolveDirectoryId("sys_school_college", schoolId, college);
        long majorId = notBlank(major) ? resolveDirectoryId("sys_school_major", schoolId, major) : 0L;
        jdbc.update("insert into sys_course (school_id, code, name, college, college_id, major, major_id, term, "
                        + "teacher, credit, status) values (?,?,?,?,?,?,?,?,?,?,?)",
                schoolId, code, name, college == null ? "" : college, collegeId, major == null ? "" : major,
                majorId, term, teacher, credit, "ENABLED");
        return jdbc.queryForObject("select id from sys_course where code = ?", Long.class, code);
    }

    /** 按学校 + 名称找学院/专业 id，找不到返回 0（课程/绑定里 0 表示未关联）。 */
    private long resolveDirectoryId(String table, long schoolId, String name) {
        if (!notBlank(name)) {
            return 0L;
        }
        List<Long> ids = jdbc.queryForList(
                "select id from " + table + " where school_id=? and name=? and deleted=0 order by id limit 1",
                Long.class, schoolId, name.trim());
        return ids.isEmpty() ? 0L : ids.get(0);
    }

    private long book(String isbn13, String title, String author, String publisher, String edition, int year,
                      BigDecimal price, String category) {
        jdbc.update("insert into sys_textbook (isbn13, title, author, publisher, edition, publish_year, price, "
                        + "category, status) values (?,?,?,?,?,?,?,?,?)",
                isbn13, title, author, publisher, edition, year, price, category, "ENABLED");
        return jdbc.queryForObject("select id from sys_textbook where isbn13 = ?", Long.class, isbn13);
    }

    private void bind(long courseId, long textbookId, String type, String teacher) {
        jdbc.update("insert into sys_course_textbook (course_id, textbook_id, bind_type, teacher, semester, source) "
                + "values (?,?,?,?,?,?)", courseId, textbookId, type, teacher, "2026-2027-1", "MANUAL");
    }

    private long pickupPoint(long schoolId, String name, String address, double lng, double lat,
                             String open, String close, int capacity, long managerId) {
        jdbc.update("insert into biz_pickup_point (school_id, name, address, longitude, latitude, open_time, "
                        + "close_time, capacity, manager_id, status) values (?,?,?,?,?,?,?,?,?,?)",
                schoolId, name, address, new BigDecimal(lng), new BigDecimal(lat), open, close, capacity, managerId,
                "ENABLED");
        return jdbc.queryForObject("select id from biz_pickup_point where name = ?", Long.class, name);
    }

    private void listing(long sellerId, long textbookId, long courseId, String title, BigDecimal price,
                         BigDecimal original, String condition, String desc, String dorm, int daysAgo) {
        listing(sellerId, textbookId, courseId, title, price, original, condition, desc, dorm, daysAgo,
                false, 1);
    }

    /** 套装书（isSet=true）必须给出 2-50 的册数；单册无论传什么都按 1 处理。 */
    private void listing(long sellerId, long textbookId, long courseId, String title, BigDecimal price,
                         BigDecimal original, String condition, String desc, String dorm, int daysAgo,
                         boolean isSet, int volumeCount) {
        int seq = ++listingSeq;
        String[] images = demoImages(seq);
        Long schoolId = courseId > 0
                ? jdbc.queryForObject("select school_id from sys_course where id=?", Long.class, courseId)
                : 1L;
        jdbc.update("insert into biz_listing (seller_id, school_id, textbook_id, course_id, title, price, "
                        + "original_price, condition_level, description, cover_url, image_count, is_set, "
                        + "volume_count, dorm, status, view_count, favorite_count, published_at) "
                        + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                sellerId, schoolId == null ? 1L : schoolId, textbookId, courseId, title, price, original, condition,
                desc, images[0], images.length, isSet ? 1 : 0,
                isSet ? Math.max(2, Math.min(volumeCount, 50)) : 1, dorm,
                "ON_SALE", 12, 2, LocalDateTime.now().minusDays(daysAgo));
        Long listingId = jdbc.queryForObject("select max(id) from biz_listing", Long.class);
        for (int i = 0; i < images.length; i++) {
            jdbc.update("insert into biz_listing_image (listing_id, url, md5, sort_no) values (?,?,?,?)",
                    listingId, images[i], "md5-" + listingId + "-" + i, i);
        }
        jdbc.update("insert into biz_track_event (user_id, session_id, event, ref_type, ref_id, page) values (?,?,?,?,?,?)",
                sellerId, "seed", "PUBLISH", "LISTING", listingId, "/pages/publish/index");
    }

    /** 演示商品的 7 张实拍图：由 tools/gen-demo-media.ps1 生成，放在 web/public/demo 下，构建后按站点根路径访问。 */
    private static String[] demoImages(int seq) {
        // 演示图只有 1..10 套，商品变多时循环复用，避免 404
        int dirIdx = ((seq - 1) % 10) + 1;
        String dir = "demo/books/" + dirIdx + "/";
        return new String[]{
                dir + "cover.jpg", dir + "back.jpg", dir + "pubdate.jpg",
                dir + "p1.jpg", dir + "p2.jpg", dir + "p3.jpg", dir + "p4.jpg"
        };
    }

    /**
     * 老库里的演示商品没有实拍图（image_count=1、图片行 url 为空、封面是空的），
     * 详情页只有一片空白。这里按商品 id 轮转 10 套演示图补齐，线上同样生效。
     */
    private void migrateListingMedia() {
        try {
            List<Long> ids = jdbc.queryForList("select id from biz_listing order by id", Long.class);
            int patched = 0;
            for (Long id : ids) {
                // 只数「库里记着、磁盘上也真的还在」的图：容器重建会丢掉 ./uploads 下的
                // 上传文件（没挂卷时），这类行看着有 7 条其实全是 404，必须一起修
                List<String> urls = jdbc.queryForList(
                        "select url from biz_listing_image where listing_id=? order by sort_no", String.class, id);
                long alive = urls.stream().filter(DataInitializer::notBlank).filter(this::mediaExists).count();
                List<String> covers = jdbc.queryForList(
                        "select cover_url from biz_listing where id=?", String.class, id);
                boolean hasCover = !covers.isEmpty() && mediaExists(covers.get(0));
                if (alive >= 7 && hasCover) {
                    continue;
                }
                String[] images = demoImages((int) ((id - 1) % 10) + 1);
                jdbc.update("update biz_listing set cover_url=?, image_count=? where id=?", images[0], images.length, id);
                jdbc.update("delete from biz_listing_image where listing_id=?", id);
                for (int i = 0; i < images.length; i++) {
                    jdbc.update("insert into biz_listing_image (listing_id, url, md5, sort_no) values (?,?,?,?)",
                            id, images[i], "md5-" + id + "-" + i, i);
                }
                patched++;
            }
            if (patched > 0) {
                log.info("演示商品实拍图迁移：{} 件商品补齐 7 张照片", patched);
            }
            int rewrited = normalizeMediaUrls();
            if (rewrited > 0) {
                log.info("历史媒体地址归一：{} 条带主机名的 /v1/files 地址改成 /api/v1/files", rewrited);
            }
        } catch (RuntimeException e) {
            log.warn("演示商品实拍图迁移跳过：{}", e.getMessage());
        }
    }

    /** 售后改为仅退款：卖家拒绝退款需填写原因并返回买家，biz_refund 补 reject_reason 列。 */
    private void migrateRefundRejectReason() {
        try {
            addColumnIfMissing("biz_refund", "reject_reason",
                    "alter table biz_refund add column reject_reason varchar(255) not null default ''");
        } catch (RuntimeException e) {
            log.warn("退款拒绝原因字段迁移跳过：{}", e.getMessage());
        }
    }

    /**
     * 商户账号在个体端发布的商品历史上没有回填 merchant_id（恒为 0），导致商户端按 merchant_id
     * 查不到自己的商品/订单、无法核销。启动时按卖家所属商户幂等回填，老数据零迁移。
     */
    private void migrateMerchantOwnership() {
        try {
            int listings = jdbc.update("update biz_listing set merchant_id = "
                    + "(select merchant_id from sys_user where sys_user.id = biz_listing.seller_id) "
                    + "where (merchant_id is null or merchant_id = 0) "
                    + "and seller_id in (select id from sys_user where merchant_id is not null and merchant_id > 0)");
            int orders = jdbc.update("update biz_orders set merchant_id = "
                    + "(select merchant_id from sys_user where sys_user.id = biz_orders.seller_id) "
                    + "where (merchant_id is null or merchant_id = 0) "
                    + "and seller_id in (select id from sys_user where merchant_id is not null and merchant_id > 0)");
            if (listings > 0 || orders > 0) {
                log.info("回填商户归属：商品 {} 条、订单 {} 条", listings, orders);
            }
        } catch (RuntimeException e) {
            log.warn("商户归属回填跳过：{}", e.getMessage());
        }
    }

    /**
     * 卖家「绑定交易账户」：sys_user 的线下收款账号与收款码列（平台不代收货款，仅作付款渠道说明与默认偏好）。
     * 老 H2/MySQL 库启动时按列存在性幂等补列；新库由 schema.sql 直接建好。
     */
    private void migrateUserPayAccounts() {
        try {
            addColumnIfMissing("sys_user", "pay_wechat_account",
                    "alter table sys_user add column pay_wechat_account varchar(64) not null default ''");
            addColumnIfMissing("sys_user", "pay_alipay_account",
                    "alter table sys_user add column pay_alipay_account varchar(64) not null default ''");
            addColumnIfMissing("sys_user", "pay_wechat_qr",
                    "alter table sys_user add column pay_wechat_qr varchar(255) not null default ''");
            addColumnIfMissing("sys_user", "pay_alipay_qr",
                    "alter table sys_user add column pay_alipay_qr varchar(255) not null default ''");
        } catch (RuntimeException e) {
            log.warn("绑定交易账户字段迁移跳过：{}", e.getMessage());
        }
    }

    /**
     * 待核销阶段的货款收款确认：biz_orders 新增「发起收款 / 双方确认付款」四列。
     * 平台不代收货款，只记录双方是否已确认结清，核销前必须双方都确认。
     */
    private void migrateOrderCollect() {
        try {
            addColumnIfMissing("biz_orders", "collect_started_at",
                    "alter table biz_orders add column collect_started_at datetime null");
            addColumnIfMissing("biz_orders", "collect_channel",
                    "alter table biz_orders add column collect_channel varchar(16) not null default ''");
            addColumnIfMissing("biz_orders", "collect_buyer_at",
                    "alter table biz_orders add column collect_buyer_at datetime null");
            addColumnIfMissing("biz_orders", "collect_seller_at",
                    "alter table biz_orders add column collect_seller_at datetime null");
        } catch (RuntimeException e) {
            log.warn("订单收款确认字段迁移跳过：{}", e.getMessage());
        }
    }

    /**
     * v1.4 增量：新增 sys_category / sys_grade 两表，补学校介绍/校长/地址、用户风控、
     * 求购置顶到期、私信风险等级、下线审核等列（幂等，H2 / MySQL 通用）。
     */
    private void migrateV14() {
        try {
            jdbc.execute("create table if not exists sys_category ("
                    + "id bigint not null auto_increment, name varchar(32) not null, "
                    + "sort int not null default 0, status varchar(16) not null default 'ENABLED', "
                    + "created_at datetime not null default current_timestamp, "
                    + "updated_at datetime not null default current_timestamp, "
                    + "deleted tinyint not null default 0, primary key (id))");
            jdbc.execute("create table if not exists sys_grade ("
                    + "id bigint not null auto_increment, school_id bigint not null default 0, "
                    + "name varchar(32) not null, sort int not null default 0, "
                    + "status varchar(16) not null default 'ENABLED', "
                    + "created_at datetime not null default current_timestamp, "
                    + "updated_at datetime not null default current_timestamp, "
                    + "deleted tinyint not null default 0, primary key (id))");
        } catch (RuntimeException e) {
            log.warn("v1.4 建表跳过：{}", e.getMessage());
        }
        try {
            addColumnIfMissing("sys_school", "intro",
                    "alter table sys_school add column intro varchar(1000) not null default ''");
            addColumnIfMissing("sys_school", "president",
                    "alter table sys_school add column president varchar(64) not null default ''");
            addColumnIfMissing("sys_school", "address",
                    "alter table sys_school add column address varchar(255) not null default ''");
            addColumnIfMissing("sys_user", "risk_flag",
                    "alter table sys_user add column risk_flag tinyint not null default 0");
            addColumnIfMissing("sys_user", "risk_reason",
                    "alter table sys_user add column risk_reason varchar(255) not null default ''");
            addColumnIfMissing("sys_user", "risk_at",
                    "alter table sys_user add column risk_at datetime null");
            addColumnIfMissing("biz_want_demand", "boost_until",
                    "alter table biz_want_demand add column boost_until datetime null");
            addColumnIfMissing("biz_message", "risk_level",
                    "alter table biz_message add column risk_level varchar(16) not null default 'LOW'");
            addColumnIfMissing("biz_message", "risk_type",
                    "alter table biz_message add column risk_type varchar(32) not null default ''");
            addColumnIfMissing("biz_promotion", "review_status",
                    "alter table biz_promotion add column review_status varchar(16) not null default 'PENDING'");
            addColumnIfMissing("biz_promotion", "review_remark",
                    "alter table biz_promotion add column review_remark varchar(255) not null default ''");
            addColumnIfMissing("biz_promotion", "reviewed_at",
                    "alter table biz_promotion add column reviewed_at datetime null");
        } catch (RuntimeException e) {
            log.warn("v1.4 补列跳过：{}", e.getMessage());
        }
        createIndexQuietly("sys_category", "sys_category_idx_sort", "sort");
        createIndexQuietly("sys_grade", "sys_grade_idx_school", "school_id, sort");
        createIndexQuietly("biz_want_demand", "biz_want_demand_idx_want_boost", "status, boost_until");
    }

    /**
     * v1.5 两级教务 + 课程适用年级：
     * 建 sys_course_grade / sys_academic_apply，补 sys_user 教务级别列，扩学校标签/介绍列。
     */
    private void migrateV15() {
        try {
            jdbc.execute("create table if not exists sys_course_grade ("
                    + "id bigint not null auto_increment, course_id bigint not null, grade_id bigint not null, "
                    + "created_at datetime not null default current_timestamp, primary key (id), "
                    + "constraint uk_course_grade unique (course_id, grade_id))");
            jdbc.execute("create table if not exists sys_academic_apply ("
                    + "id bigint not null auto_increment, user_id bigint not null, school_id bigint not null, "
                    + "college_id bigint not null default 0, level varchar(16) not null default 'SCHOOL', "
                    + "real_name varchar(32) not null default '', phone varchar(20) not null default '', "
                    + "reason varchar(500) not null default '', status varchar(16) not null default 'PENDING', "
                    + "review_remark varchar(255) not null default '', reviewed_by bigint null, reviewed_at datetime null, "
                    + "created_at datetime not null default current_timestamp, "
                    + "updated_at datetime not null default current_timestamp, deleted tinyint not null default 0, "
                    + "primary key (id))");
        } catch (RuntimeException e) {
            log.warn("v1.5 建表跳过：{}", e.getMessage());
        }
        try {
            addColumnIfMissing("sys_user", "academic_level",
                    "alter table sys_user add column academic_level varchar(16) not null default 'SCHOOL'");
            addColumnIfMissing("sys_user", "academic_college_id",
                    "alter table sys_user add column academic_college_id bigint not null default 0");
        } catch (RuntimeException e) {
            log.warn("v1.5 补列跳过：{}", e.getMessage());
        }
        widenSchoolColumns();
        createIndexQuietly("sys_course_grade", "sys_course_grade_idx_grade", "grade_id");
        createIndexQuietly("sys_academic_apply", "sys_academic_apply_idx_user", "user_id, status");
        createIndexQuietly("sys_academic_apply", "sys_academic_apply_idx_status", "status, created_at");
    }

    /**
     * v1.16 逐级定位：学校/学院/专业/年级编码 + 课程挂学院/专业 id。
     * 幂等补列后回填演示数据（学校代码、平台年级代码、专业代码、学院序号码、课程 college_id/major_id），
     * 老库升级不需要重新灌种子。
     */
    private void migrateV16() {
        try {
            addColumnIfMissing("sys_school", "code",
                    "alter table sys_school add column code varchar(32) not null default ''");
            addColumnIfMissing("sys_school_college", "code",
                    "alter table sys_school_college add column code varchar(32) not null default ''");
            addColumnIfMissing("sys_school_major", "code",
                    "alter table sys_school_major add column code varchar(32) not null default ''");
            addColumnIfMissing("sys_grade", "code",
                    "alter table sys_grade add column code varchar(16) not null default ''");
            addColumnIfMissing("sys_course", "college_id",
                    "alter table sys_course add column college_id bigint not null default 0");
            addColumnIfMissing("sys_course", "major_id",
                    "alter table sys_course add column major_id bigint not null default 0");
        } catch (RuntimeException e) {
            log.warn("v1.6 补列跳过：{}", e.getMessage());
            return;
        }
        try {
            backfillSchoolCodes();
            backfillGradeCodes();
            // 旧版本平台年级「研究生」已被研一/研二/研三替代，无编码，清理其绑定并软删避免出现在逐级定位里
            jdbc.update("delete from sys_course_grade where grade_id in "
                    + "(select id from sys_grade where school_id=0 and name='研究生' and (code is null or code=''))");
            int legacy = jdbc.update("update sys_grade set deleted=1, status='DISABLED' "
                    + "where school_id=0 and name='研究生' and (code is null or code='')");
            if (legacy > 0) {
                log.info("v1.6 软删旧平台年级「研究生」{} 条", legacy);
            }
            backfillMajorCodes();
            backfillCollegeCodes();
            backfillCourseDirectoryIds();
        } catch (RuntimeException e) {
            log.warn("v1.6 编码回填跳过：{}", e.getMessage());
        }
    }

    /**
     * v1.17 广场：建 biz_channel / biz_channel_post / biz_channel_follow / biz_channel_post_like /
     * biz_channel_post_comment 五张表（H2 老库幂等兜底，MySQL 正式 DDL 由 deploy/update-server.sh 负责），
     * 补公共频道与所有已录入学校的专属频道，并种少量演示动态（公共频道只聚合「其他学校 + 近期 + 有互动」的内容）。
     */
    private void migratePlaza() {
        try {
            jdbc.execute("create table if not exists biz_channel ("
                    + "id bigint not null auto_increment, school_id bigint not null default 0, "
                    + "name varchar(64) not null, type varchar(16) not null default 'SCHOOL', "
                    + "intro varchar(255) not null default '', status varchar(16) not null default 'ENABLED', "
                    + "sort_no int not null default 0, created_at datetime not null default current_timestamp, "
                    + "updated_at datetime not null default current_timestamp, primary key (id), "
                    + "constraint biz_channel_uk_channel_school unique (school_id))");
            jdbc.execute("create table if not exists biz_channel_post ("
                    + "id bigint not null auto_increment, channel_id bigint not null, author_id bigint not null, "
                    + "content varchar(1000) not null, images varchar(2000) not null default '', "
                    + "view_count int not null default 0, like_count int not null default 0, "
                    + "comment_count int not null default 0, "
                    + "status varchar(16) not null default 'PUBLISHED', "
                    + "created_at datetime not null default current_timestamp, "
                    + "updated_at datetime not null default current_timestamp, primary key (id))");
            jdbc.execute("create table if not exists biz_channel_follow ("
                    + "id bigint not null auto_increment, user_id bigint not null, channel_id bigint not null, "
                    + "created_at datetime not null default current_timestamp, primary key (id), "
                    + "constraint biz_channel_follow_uk_channel_follow_user unique (user_id, channel_id))");
            jdbc.execute("create table if not exists biz_channel_post_like ("
                    + "id bigint not null auto_increment, post_id bigint not null, user_id bigint not null, "
                    + "created_at datetime not null default current_timestamp, primary key (id), "
                    + "constraint biz_channel_post_like_uk_post_like_user unique (post_id, user_id))");
            jdbc.execute("create table if not exists biz_channel_post_comment ("
                    + "id bigint not null auto_increment, post_id bigint not null, user_id bigint not null, "
                    + "content varchar(500) not null, parent_id bigint not null default 0, "
                    + "reply_to_user_id bigint not null default 0, like_count int not null default 0, "
                    + "created_at datetime not null default current_timestamp, "
                    + "primary key (id))");
            jdbc.execute("create table if not exists biz_channel_post_comment_like ("
                    + "id bigint not null auto_increment, comment_id bigint not null, user_id bigint not null, "
                    + "created_at datetime not null default current_timestamp, primary key (id), "
                    + "constraint biz_channel_post_comment_like_uk_comment_like_user unique (comment_id, user_id))");
            jdbc.execute("create table if not exists biz_channel_post_comment_hide ("
                    + "id bigint not null auto_increment, comment_id bigint not null, user_id bigint not null, "
                    + "created_at datetime not null default current_timestamp, primary key (id), "
                    + "constraint biz_channel_post_comment_hide_uk_comment_hide_user unique (comment_id, user_id))");
        } catch (RuntimeException e) {
            log.warn("广场建表跳过：{}", e.getMessage());
            return;
        }
        // v1.17.1：老库（表已存在但没有 view_count）补浏览量列；新库建表时已带该列，下面会因列已存在而跳过
        try {
            jdbc.execute("alter table biz_channel_post add column view_count int not null default 0");
        } catch (RuntimeException ignored) {
            // 列已存在
        }
        // v1.17.2：老库评论表补楼中楼回复与评论点赞列
        try {
            jdbc.execute("alter table biz_channel_post_comment add column parent_id bigint not null default 0");
        } catch (RuntimeException ignored) {
            // 列已存在
        }
        try {
            jdbc.execute("alter table biz_channel_post_comment add column reply_to_user_id bigint not null default 0");
        } catch (RuntimeException ignored) {
            // 列已存在
        }
        try {
            jdbc.execute("alter table biz_channel_post_comment add column like_count int not null default 0");
        } catch (RuntimeException ignored) {
            // 列已存在
        }
        createIndexQuietly("biz_channel", "biz_channel_idx_channel_type", "type, sort_no");
        createIndexQuietly("biz_channel_post", "biz_channel_post_idx_channel_status_created",
                "channel_id, status, created_at");
        createIndexQuietly("biz_channel_post", "biz_channel_post_idx_status_created", "status, created_at");
        createIndexQuietly("biz_channel_post", "biz_channel_post_idx_author", "author_id, created_at");
        createIndexQuietly("biz_channel_follow", "biz_channel_follow_idx_channel", "channel_id");
        createIndexQuietly("biz_channel_post_like", "biz_channel_post_like_idx_user", "user_id");
        createIndexQuietly("biz_channel_post_comment", "biz_channel_post_comment_idx_comment_post",
                "post_id, parent_id, created_at");
        createIndexQuietly("biz_channel_post_comment", "biz_channel_post_comment_idx_comment_parent",
                "parent_id, created_at");
        createIndexQuietly("biz_channel_post_comment_like", "biz_channel_post_comment_like_idx_comment_like_user",
                "user_id");
        createIndexQuietly("biz_channel_post_comment_hide", "biz_channel_post_comment_hide_idx_comment_hide_user",
                "user_id");
        try {
            ensurePlazaChannels();
            seedPlazaDemo();
        } catch (RuntimeException e) {
            log.warn("广场频道/演示数据初始化跳过：{}", e.getMessage());
        }
    }

    /** 补公共频道（school_id=0）并为每所已录入、未删除的学校同步一个专属频道（改名/启停同步）。 */
    private void ensurePlazaChannels() {
        Long pub = jdbc.queryForObject("select count(*) from biz_channel where school_id=0", Long.class);
        if (pub == null || pub == 0) {
            jdbc.update("insert into biz_channel (school_id, name, type, intro, status, sort_no) values (?,?,?,?,?,?)",
                    0L, "公共频道", "PUBLIC", "聚合各校频道的近期优质内容", "ENABLED", 0);
        }
        List<Map<String, Object>> schools = jdbc.queryForList(
                "select id, name, status from sys_school where deleted=0");
        List<Map<String, Object>> channels = jdbc.queryForList(
                "select id, school_id, name, status from biz_channel where school_id > 0");
        Map<Long, Map<String, Object>> bySchool = new HashMap<>();
        for (Map<String, Object> c : channels) {
            Object sid = c.get("school_id");
            if (sid instanceof Number) {
                bySchool.put(((Number) sid).longValue(), c);
            }
        }
        for (Map<String, Object> s : schools) {
            Object idObj = s.get("id");
            if (!(idObj instanceof Number)) {
                continue;
            }
            long sid = ((Number) idObj).longValue();
            String name = s.get("name") == null || String.valueOf(s.get("name")).isBlank()
                    ? "学校频道" : String.valueOf(s.get("name")).trim();
            String status = "ENABLED".equalsIgnoreCase(String.valueOf(s.get("status"))) ? "ENABLED" : "DISABLED";
            Map<String, Object> c = bySchool.get(sid);
            if (c == null) {
                try {
                    jdbc.update("insert into biz_channel (school_id, name, type, intro, status, sort_no) "
                                    + "values (?,?,?,?,?,?)",
                            sid, name, "SCHOOL", name + "的校园频道，分享学习与校园生活", status, 0);
                } catch (RuntimeException ignored) {
                    // 并发/唯一键（school_id）兜底，下次启动再同步
                }
            } else {
                long cid = ((Number) c.get("id")).longValue();
                if (!name.equals(String.valueOf(c.get("name")))
                        || !status.equals(String.valueOf(c.get("status")))) {
                    jdbc.update("update biz_channel set name=?, status=? where id=?", name, status, cid);
                }
            }
        }
    }

    /**
     * 广场演示动态：只在 biz_channel_post 为空时种一次。
     * 桂电/深大各一条带赞评的动态（公共频道会聚合给桂航用户看）、桂电一条零互动动态（只进本校频道，验证「优质」门槛）、
     * 桂航一条本校动态（本校频道显示；对桂航用户不出现在公共频道）。
     */
    private void seedPlazaDemo() {
        Long posts = jdbc.queryForObject("select count(*) from biz_channel_post", Long.class);
        if (posts != null && posts > 0) {
            return;
        }
        long gdChannel = channelIdBySchoolName("桂林电子科技大学");
        long szChannel = channelIdBySchoolName("深圳大学");
        long gxChannel = channelIdBySchoolName("桂林航天工业学院");
        long gdUser = plazaDemoUser("13900000011", "桂电小陈", "桂林电子科技大学",
                "计算机与信息安全学院", "软件工程");
        long szUser = plazaDemoUser("13900000012", "深大阿琳", "深圳大学",
                "计算机与软件学院", "计算机科学与技术");
        long buyerId = userId("13800000002");
        long sellerId = userId("13800000003");
        if (gdChannel <= 0 || gdUser <= 0) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        long p1 = insertPlazaPost(gdChannel, gdUser,
                "期末复习季，整理了一份《数据结构》重点题型清单，有需要的同学可以到本校频道交流～", now.minusHours(5));
        long p2 = 0;
        if (szChannel > 0 && szUser > 0) {
            p2 = insertPlazaPost(szChannel, szUser,
                    "图书馆四楼靠窗的位置超适合背书，今天还捡到两本学长留下的考研笔记，分享给需要的同学。",
                    now.minusDays(1));
        }
        insertPlazaPost(gdChannel, gdUser,
                "求推荐二手《概率论与数理统计》教材，7 成新以上就可以，有出的同学欢迎留言～", now.minusHours(2));
        if (gxChannel > 0 && buyerId > 0) {
            insertPlazaPost(gxChannel, buyerId,
                    "本周三晚上在图书馆西门自提点交接教材，有顺路的同学可以一起～", now.minusHours(8));
        }
        if (buyerId > 0) {
            addPlazaLike(p1, buyerId);
            addPlazaComment(p1, buyerId, "太实用了，已经收藏，谢谢分享！", now.minusHours(4));
            if (p2 > 0) {
                addPlazaLike(p2, buyerId);
                addPlazaComment(p2, buyerId, "四楼靠窗确实很安静，推荐！", now.minusHours(20));
            }
        }
        if (sellerId > 0 && sellerId != buyerId) {
            addPlazaLike(p1, sellerId);
        }
        log.info("广场演示数据初始化完成：桂电频道动态 2 条、深大频道 {} 条、桂航频道 {} 条",
                p2 > 0 ? 1 : 0, gxChannel > 0 && buyerId > 0 ? 1 : 0);
    }

    private long channelIdBySchoolName(String schoolName) {
        List<Long> ids = jdbc.queryForList("select c.id from biz_channel c join sys_school s on s.id = c.school_id "
                + "where s.name=? and s.deleted=0 and c.status='ENABLED' order by c.id limit 1", Long.class, schoolName);
        return ids.isEmpty() ? 0L : ids.get(0);
    }

    private long plazaDemoUser(String phone, String nickname, String schoolName, String college, String major) {
        long exist = userId(phone);
        if (exist > 0) {
            return exist;
        }
        List<Long> schoolIds = jdbc.queryForList(
                "select id from sys_school where name=? and deleted=0 order by id limit 1",
                Long.class, schoolName);
        if (schoolIds.isEmpty()) {
            return 0L;
        }
        jdbc.update("insert into sys_user (nickname, phone, real_name, student_no, school_id, college, major, "
                        + "grade, dorm, credit_score, id_verified, face_verified, student_verified, role, "
                        + "verify_state, status, avatar) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                nickname, phone, nickname, "", schoolIds.get(0), college, major, "2023", "", 100,
                1, 1, 1, "STUDENT", "VERIFIED", "NORMAL", "");
        long id = userId(phone);
        if (id > 0) {
            jdbc.update("insert into user_auth (user_id, auth_type, identifier, credential, verified) "
                    + "values (?,?,?,?,?)", id, "PASSWORD", phone, encoder.encode("123456"), 1);
        }
        return id;
    }

    private long insertPlazaPost(long channelId, long authorId, String content, LocalDateTime createdAt) {
        jdbc.update("insert into biz_channel_post (channel_id, author_id, content, images, like_count, "
                        + "comment_count, status, created_at, updated_at) values (?,?,?,?,?,?,?,?,?)",
                channelId, authorId, content, "", 0, 0, "PUBLISHED", createdAt, createdAt);
        Long id = jdbc.queryForObject("select max(id) from biz_channel_post", Long.class);
        return id == null ? 0L : id;
    }

    private void addPlazaLike(long postId, long userId) {
        if (postId <= 0 || userId <= 0) {
            return;
        }
        Long exists = jdbc.queryForObject(
                "select count(*) from biz_channel_post_like where post_id=? and user_id=?",
                Long.class, postId, userId);
        if (exists != null && exists > 0) {
            return;
        }
        jdbc.update("insert into biz_channel_post_like (post_id, user_id, created_at) values (?,?,?)",
                postId, userId, LocalDateTime.now());
        jdbc.update("update biz_channel_post set like_count = like_count + 1 where id=?", postId);
    }

    private void addPlazaComment(long postId, long userId, String content, LocalDateTime createdAt) {
        if (postId <= 0 || userId <= 0) {
            return;
        }
        jdbc.update("insert into biz_channel_post_comment (post_id, user_id, content, created_at) values (?,?,?,?)",
                postId, userId, content, createdAt);
        jdbc.update("update biz_channel_post set comment_count = comment_count + 1 where id=?", postId);
    }

    private void backfillSchoolCodes() {
        int n = 0;
        for (String[] row : new String[][]{{"桂林航天工业学院", "4145011825", "11825"},
                {"桂林电子科技大学", "4145010595", "10595"}, {"深圳大学", "4144010590", "10590"}}) {
            n += jdbc.update("update sys_school set code=? where name=? and (code is null or code='' or code=?)",
                    row[1], row[0], row[2]);
        }
        if (n > 0) {
            log.info("v1.6 回填学校代码 {} 条", n);
        }
    }

    private void backfillGradeCodes() {
        int n = 0;
        for (String[] pair : GRADE_CODES) {
            n += jdbc.update("update sys_grade set code=? where name=? and (code is null or code='')",
                    pair[1], pair[0]);
        }
        if (n > 0) {
            log.info("v1.6 回填年级代码 {} 条", n);
        }
    }

    private void backfillMajorCodes() {
        int n = 0;
        for (Map.Entry<String, String> e : MAJOR_CODES.entrySet()) {
            n += jdbc.update("update sys_school_major set code=? where name=? and (code is null or code='')",
                    e.getValue(), e.getKey());
        }
        if (n > 0) {
            log.info("v1.6 回填专业代码 {} 条", n);
        }
    }

    private void backfillCollegeCodes() {
        List<Long> schoolIds = jdbc.queryForList("select distinct school_id from sys_school_college", Long.class);
        int n = 0;
        for (Long schoolId : schoolIds) {
            List<Long> collegeIds = jdbc.queryForList(
                    "select id from sys_school_college where school_id=? and (code is null or code='') "
                            + "order by sort_no, id", Long.class, schoolId);
            for (Long collegeId : collegeIds) {
                String code = String.format("%02d", n + 1);
                n += jdbc.update("update sys_school_college set code=? where id=?", code, collegeId);
            }
        }
        if (n > 0) {
            log.info("v1.6 回填学院编码 {} 条", n);
        }
    }

    private void backfillCourseDirectoryIds() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, school_id, college, major, college_id, major_id from sys_course "
                        + "where (college_id is null or college_id=0 or major_id is null or major_id=0) and deleted=0");
        int n = 0;
        for (Map<String, Object> row : rows) {
            long courseId = ((Number) row.get("id")).longValue();
            long schoolId = ((Number) row.get("school_id")).longValue();
            String college = row.get("college") == null ? "" : String.valueOf(row.get("college"));
            String major = row.get("major") == null ? "" : String.valueOf(row.get("major"));
            long collegeId = row.get("college_id") == null ? 0L : ((Number) row.get("college_id")).longValue();
            long majorId = row.get("major_id") == null ? 0L : ((Number) row.get("major_id")).longValue();
            if (collegeId <= 0) {
                collegeId = resolveDirectoryId("sys_school_college", schoolId, college);
            }
            if (majorId <= 0 && notBlank(major)) {
                majorId = resolveDirectoryId("sys_school_major", schoolId, major);
            }
            n += jdbc.update("update sys_course set college_id=?, major_id=? where id=?",
                    collegeId, majorId, courseId);
        }
        if (n > 0) {
            log.info("v1.6 回填课程学院/专业关联 {} 条", n);
        }
    }

    /** 学校标签扩到 255、学校介绍改大文本（富文本 HTML）：H2 用 alter column，MySQL 用 modify column。 */
    private void widenSchoolColumns() {
        try {
            Integer len = jdbc.queryForObject("select character_maximum_length from information_schema.columns "
                    + "where lower(table_name)='sys_school' and lower(column_name)='tags'", Integer.class);
            if (len != null && len < 255) {
                jdbc.execute("alter table sys_school alter column tags varchar(255)");
            }
        } catch (RuntimeException h2Fail) {
            try {
                jdbc.execute("alter table sys_school modify column tags varchar(255)");
            } catch (RuntimeException e) {
                log.warn("v1.5 学校标签列扩容跳过：{}", e.getMessage());
            }
        }
        try {
            String type = jdbc.queryForObject("select data_type from information_schema.columns "
                    + "where lower(table_name)='sys_school' and lower(column_name)='intro'", String.class);
            boolean wide = type != null && (type.toLowerCase().contains("clob") || type.toLowerCase().contains("text"));
            if (!wide) {
                try {
                    jdbc.execute("alter table sys_school alter column intro clob");
                } catch (RuntimeException h2Fail) {
                    jdbc.execute("alter table sys_school modify column intro longtext");
                }
            }
        } catch (RuntimeException e) {
            log.warn("v1.5 学校介绍列扩容跳过：{}", e.getMessage());
        }
    }

    /** 建索引失败（已存在 / MySQL 不支持 if not exists）不影响启动。 */
    private void createIndexQuietly(String table, String index, String columns) {
        try {
            jdbc.execute("create index if not exists " + index + " on " + table + " (" + columns + ")");
        } catch (RuntimeException ignored) {
            // 索引非查询正确性关键；MySQL 的索引由 deploy/update-server.sh 负责
        }
    }

    /** v1.4 首启种子：图书类别 6 条（表为空才插）、平台通用年级 5 条（无 school_id=0 行才插）。 */
    private void seedBaseData() {
        try {
            Long cats = jdbc.queryForObject("select count(*) from sys_category", Long.class);
            if (cats == null || cats == 0) {
                String[] names = {"公共课教材", "专业课教材", "考研考证", "语言学习", "文学小说", "其他"};
                for (int i = 0; i < names.length; i++) {
                    jdbc.update("insert into sys_category (name, sort, status) values (?,?,?)",
                            names[i], i + 1, "ENABLED");
                }
                log.info("v1.4 种子：图书类别 6 条");
            }
            Long grades = jdbc.queryForObject(
                    "select count(*) from sys_grade where school_id=0 and deleted=0", Long.class);
            String[] names = {"大一", "大二", "大三", "大四", "研一", "研二", "研三", "博士", "博士后"};
            if (grades == null || grades == 0) {
                for (int i = 0; i < names.length; i++) {
                    jdbc.update("insert into sys_grade (school_id, name, code, sort, status) values (?,?,?,?,?)",
                            0L, names[i], GRADE_CODES[i][1], i + 1, "ENABLED");
                }
                log.info("v1.5 种子：平台通用年级 " + names.length + " 条");
            } else {
                for (int i = 0; i < names.length; i++) {
                    Long exists = jdbc.queryForObject("select count(*) from sys_grade where school_id=0 and name=? and deleted=0",
                            Long.class, names[i]);
                    if (exists == null || exists == 0) {
                        jdbc.update("insert into sys_grade (school_id, name, code, sort, status) values (?,?,?,?,?)",
                                0L, names[i], GRADE_CODES[i][1], i + 1, "ENABLED");
                    }
                }
            }
            // 课程适用年级：老库/新库没有任何映射时，给已有课程兜底绑定平台前两个年级，方便演示与选课。
            Long cg = jdbc.queryForObject("select count(*) from sys_course_grade", Long.class);
            if (cg == null || cg == 0) {
                Long g1 = jdbc.queryForObject("select id from sys_grade where school_id=0 and name='大一' and deleted=0 order by sort limit 1", Long.class);
                Long g2 = jdbc.queryForObject("select id from sys_grade where school_id=0 and name='大二' and deleted=0 order by sort limit 1", Long.class);
                if (g1 != null) {
                    jdbc.update("insert into sys_course_grade (course_id, grade_id) select id, ? from sys_course where deleted=0", g1);
                }
                if (g2 != null) {
                    jdbc.update("insert into sys_course_grade (course_id, grade_id) select id, ? from sys_course where deleted=0", g2);
                }
                log.info("v1.5 种子：课程适用年级兜底（大一/大二）");
            }
        } catch (RuntimeException e) {
            log.warn("v1.4 种子跳过：{}", e.getMessage());
        }
        seedGuangxiSchools();
        seedGuilinVirtualTextbooks();
        seedAccount4083Listings();
    }

    /** 通用补列：按 information_schema 判断列是否存在，不存在才执行 DDL（H2 / MySQL 通用）。 */
    private void addColumnIfMissing(String table, String column, String ddl) {
        Integer cnt = jdbc.queryForObject(
                "select count(*) from information_schema.columns "
                        + "where lower(table_name)='" + table + "' and lower(column_name)='" + column + "'",
                Integer.class);
        if (cnt != null && cnt > 0) {
            return;
        }
        jdbc.execute(ddl);
        log.info("补列：{}.{}", table, column);
    }

    /**
     * 卖家可手填的书籍补充信息（副标题/版次/出版日期/ISBN-10/分类/内容简介）落 biz_listing。
     * 老 H2/MySQL 库按列存在性幂等补列；新库由 schema.sql 直接建好。
     */
    private void migrateListingBookMeta() {
        try {
            Integer cnt = jdbc.queryForObject(
                    "select count(*) from information_schema.columns "
                            + "where lower(table_name)='biz_listing' and lower(column_name)='book_subtitle'",
                    Integer.class);
            if (cnt != null && cnt > 0) {
                return;
            }
            jdbc.execute("alter table biz_listing add column book_subtitle varchar(128) not null default ''");
            jdbc.execute("alter table biz_listing add column book_edition varchar(32) not null default ''");
            jdbc.execute("alter table biz_listing add column book_pub_date varchar(32) not null default ''");
            jdbc.execute("alter table biz_listing add column book_isbn10 varchar(10) not null default ''");
            jdbc.execute("alter table biz_listing add column book_category varchar(32) not null default ''");
            jdbc.execute("alter table biz_listing add column book_gist varchar(1000) not null default ''");
            log.info("商品表补列：biz_listing 书籍补充信息（副标题/版次/出版日期/ISBN-10/分类/内容简介）");
        } catch (RuntimeException e) {
            log.warn("书籍补充信息字段迁移跳过：{}", e.getMessage());
        }
    }

    /**
     * 卖家「我的取书点」：biz_pickup_point 新增 owner_id（0=学校/平台自提点，>0=卖家个人取书点）。
     * 老 H2/MySQL 库按列存在性幂等补列并补索引；新库由 schema.sql 直接建好。
     */
    private void migratePickupPointOwner() {
        try {
            Integer cnt = jdbc.queryForObject(
                    "select count(*) from information_schema.columns "
                            + "where lower(table_name)='biz_pickup_point' and lower(column_name)='owner_id'",
                    Integer.class);
            if (cnt != null && cnt > 0) {
                return;
            }
            jdbc.execute("alter table biz_pickup_point add column owner_id bigint not null default 0");
            try {
                jdbc.execute("create index if not exists biz_pickup_point_owner on biz_pickup_point(owner_id, status)");
            } catch (RuntimeException ignored) {
                // 索引已存在或无权限时忽略，列才是查询正确性的关键
            }
            log.info("自提点表补列：biz_pickup_point.owner_id");
        } catch (RuntimeException e) {
            log.warn("取书点归属字段迁移跳过：{}", e.getMessage());
        }
    }

    /**
     * 支付宝手机网站支付链接约 1KB，早期 biz_payment.pay_url 只有 VARCHAR(512)，
     * 移动端跳转支付会因字段超长直接 50000。按当前库方言原地放宽到 1200。
     */
    private void migratePaymentPayUrl() {
        try {
            Integer len = jdbc.queryForObject(
                    "select character_maximum_length from information_schema.columns "
                            + "where lower(table_name)='biz_payment' and lower(column_name)='pay_url'",
                    Integer.class);
            if (len == null || len >= 1200) {
                return;
            }
            boolean mysql = false;
            try {
                jdbc.queryForObject("select database()", String.class);
                mysql = true;
            } catch (RuntimeException ignored) {
                // H2 没有 database()，走 H2 方言
            }
            if (mysql) {
                jdbc.execute("alter table biz_payment modify column pay_url varchar(1200) not null default ''");
            } else {
                jdbc.execute("alter table biz_payment alter column pay_url set data type varchar(1200)");
            }
            log.info("支付链接字段扩容：biz_payment.pay_url {} -> 1200", len);
        } catch (RuntimeException e) {
            log.warn("支付链接字段扩容跳过：{}", e.getMessage());
        }
    }

    /**
     * 早期上传接口返回的是绝对地址（http://主机/v1/files/...），线上 Nginx 只反代 /api/，
     * 这些行永远 404。这里把「带主机名 + /v1/files/」统一改成站内 /api/v1/files/。
     */
    private int normalizeMediaUrls() {
        List<java.util.Map<String, Object>> rows = jdbc.queryForList(
                "select id, cover_url, video_url from biz_listing");
        int n = 0;
        for (java.util.Map<String, Object> row : rows) {
            Object id = row.get("id");
            String cover = normalizeMedia(String.valueOf(row.get("cover_url")));
            String video = normalizeMedia(String.valueOf(row.get("video_url")));
            String oldCover = String.valueOf(row.get("cover_url"));
            String oldVideo = String.valueOf(row.get("video_url"));
            if (!cover.equals(oldCover) || !video.equals(oldVideo)) {
                jdbc.update("update biz_listing set cover_url=?, video_url=? where id=?", cover, video, id);
                n++;
            }
        }
        List<java.util.Map<String, Object>> images = jdbc.queryForList(
                "select id, url from biz_listing_image");
        for (java.util.Map<String, Object> row : images) {
            String url = String.valueOf(row.get("url"));
            String fixed = normalizeMedia(url);
            if (!fixed.equals(url)) {
                jdbc.update("update biz_listing_image set url=? where id=?", fixed, row.get("id"));
                n++;
            }
        }
        return n;
    }

    private static String normalizeMedia(String url) {
        if (url == null) {
            return "";
        }
        String s = url.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^https?://[^/]+(/v1/files/.*)$", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(s);
        if (m.matches()) {
            return "/api" + m.group(1);
        }
        return s;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    /**
     * 判断库里记的媒体地址还能不能用：
     * <ul>
     *   <li>空 → 不可用</li>
     *   <li>上传文件（{@code /api/v1/files/<月>/<名>} 或 {@code /v1/files/...}）→ 查上传目录里有没有这个文件，
     *       容器重建把 ./uploads 丢过一次，数据库还留着 7 条指向空气的记录</li>
     *   <li>其它（demo/books/...、http 外链）→ 视为可用，由前端兜底</li>
     * </ul>
     */
    private boolean mediaExists(String url) {
        if (!notBlank(url)) {
            return false;
        }
        String s = url.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^(?:https?://[^/]+)?/(?:api/)?v1/files/(\\d{6})/([A-Za-z0-9]+\\.[A-Za-z0-9]+)$")
                .matcher(s);
        if (!m.matches()) {
            return true;
        }
        return java.nio.file.Files.isRegularFile(uploadRoot.resolve(m.group(1)).resolve(m.group(2)));
    }
}

package tracing;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ExampleTemplates {
    private ExampleTemplates() { }

    public record Example(String name, String description, List<String> fields, String body) {
        @Override public String toString() { return name; }

        public String render(Map<String, String> values) {
            String rendered = body;
            for (String field : fields) {
                String value = values.getOrDefault(field, "").trim();
                rendered = rendered.replace("${" + field + "}",
                        value.isEmpty() ? "【待填写：" + field + "】" : value);
            }
            return rendered;
        }

        public Map<String, String> emptyValues() {
            Map<String, String> values = new LinkedHashMap<>();
            for (String field : fields) values.put(field, "");
            return values;
        }
    }

    public static final List<Example> ALL = List.of(
            new Example("自定义", "直接在下方输入或粘贴文字。", List.of(), ""),
            new Example("入团申请书", "填写个人事实后生成草稿，再按本人情况修改。",
                    List.of("姓名", "班级", "职务", "具体经历", "日期"),
                    "敬爱的团组织：\n\n"
                    + "我申请加入中国共产主义青年团。我是${班级}的${姓名}，现担任${职务}。"
                    + "在学习和集体生活中，${具体经历}。\n\n"
                    + "我希望在团组织的教育和帮助下继续提高自己，认真学习，团结同学，"
                    + "主动参加集体活动，以实际行动争取早日加入中国共产主义青年团。\n\n"
                    + "请团组织考验我。\n\n此致\n敬礼！\n\n申请人：${姓名}\n${日期}"),
            new Example("入团志愿", "填写真实经历和岗位，再编辑志愿正文。",
                    List.of("姓名", "班级", "职务", "具体经历", "今后打算"),
                    "我志愿加入中国共产主义青年团。\n\n"
                    + "我是${班级}的${姓名}，现担任${职务}。"
                    + "通过学习和参加集体活动，我进一步了解了共青团，也认识到青年应当"
                    + "在学习、劳动和服务中承担责任。${具体经历}。\n\n"
                    + "如果能够加入团组织，我会${今后打算}；如果暂时未能加入，"
                    + "我也会继续查找不足，认真改进，接受团组织的考验。"),
            new Example("介绍人意见 · 教师", "供教师本人核实、修改和填写的示例。",
                    List.of("学生姓名", "班级", "具体表现", "需要改进之处"),
                    "${学生姓名}同学是${班级}学生。作为教师，我观察到该同学${具体表现}。"
                    + "该同学仍需在${需要改进之处}方面继续提高。"
                    + "经了解和考虑，我愿意介绍该同学加入中国共产主义青年团。"),
            new Example("介绍人意见 · 同学", "供介绍同学本人核实、修改和填写的示例。",
                    List.of("学生姓名", "班级", "具体表现", "需要改进之处"),
                    "${学生姓名}同学是${班级}学生。作为同学，我在日常学习和集体活动中看到该同学"
                    + "${具体表现}。该同学还可以在${需要改进之处}方面继续努力。"
                    + "经认真考虑，我愿意介绍该同学加入中国共产主义青年团。")
    );
}
